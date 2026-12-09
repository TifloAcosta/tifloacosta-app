import Foundation
import SwiftUI

// A stop signal can be updated by the UI while the worker is in an awaited
// network transfer. Cancellation is cooperative; no access to the installer.
private final class ReaderNeuralStopSignal: @unchecked Sendable {
    private let lock=NSLock()
    private var value=ReaderNeuralInstallCoordinator.Stop.proceed
    func read()->ReaderNeuralInstallCoordinator.Stop {
        lock.lock();defer{lock.unlock()};return value
    }
    func pause(){lock.lock();defer{lock.unlock()};if value == .proceed{value = .pause}}
    func cancel(){lock.lock();defer{lock.unlock()};value = .cancel}
}

// One actor per private model root. Reject other work while awaiting an
// install; it is the only caller of the non-UI installer instance.
private actor ReaderNeuralInstallWorker {
    typealias P=ReaderNeuralInstallPresentation
    private var service:ReaderNeuralVoiceInstaller?
    private var busy=false
    func initialize(_ approved:Set<String>)->(String?,[String:P.State]) {
        guard !busy,!approved.isEmpty else{return (nil,[:])}
        if service==nil {
            do {
                let base=try FileManager.default.url(for:.applicationSupportDirectory,in:.userDomainMask,appropriateFor:nil,create:true)
                var root=base.appendingPathComponent("reader-neural-models-v1",isDirectory:true)
                if !FileManager.default.fileExists(atPath:root.path) {
                    try FileManager.default.createDirectory(at:root,withIntermediateDirectories:false)
                }
                let v=try root.resourceValues(forKeys:[.isDirectoryKey,.isSymbolicLinkKey])
                guard v.isDirectory==true,v.isSymbolicLink==false else{throw CocoaError(.fileReadNoPermission)}
                var options=URLResourceValues()
                options.isExcludedFromBackup=true
                try root.setResourceValues(options)
                service=ReaderNeuralVoiceInstaller.production(root:root)
            } catch {
                return (nil,Dictionary(uniqueKeysWithValues:approved.map{($0,P.State(phase:.blocked))}))
            }
        }
        guard let service else{return (nil,[:])}
        let journal=service.pending()
        guard journal != .invalid else{return (nil,Dictionary(uniqueKeysWithValues:approved.map{($0,P.State(phase:.blocked))}))}
        var pending:String?
        if case .ready(let snapshot)=journal{pending=snapshot.references.keys.first}
        return (pending,Dictionary(uniqueKeysWithValues:approved.map{voice in
            if voice==pending{return (voice,P.State(phase:.paused,storage:service.storage(voice).map{P.Storage(required:$0.required,free:$0.free)}))}
            if let lease=service.acquireForReading(voice){
                service.release(lease);return (voice,P.State(phase:.installed,storage:service.storage(voice).map{P.Storage(required:$0.required,free:$0.free)}))
            }
            return (voice,P.State(phase:.available,storage:service.storage(voice).map{P.Storage(required:$0.required,free:$0.free)}))
        }))
    }
    func install(_ voice:String,signal:ReaderNeuralStopSignal,progress:@escaping @Sendable (Int64,Int64)->Void) async -> ReaderNeuralVoiceInstaller.Outcome {
        guard !busy,let service else{return .restartRequired}
        busy=true;defer{busy=false}
        return await service.install(voice,stop:{signal.read()},progress:progress)
    }
    func cancelPaused(_ voice:String)->ReaderNeuralVoiceInstaller.Outcome {
        guard !busy,let service else{return .restartRequired}
        return service.cancelPaused(voice)
    }
    func storage(_ voice:String)->P.Storage? {
        guard !busy else{return nil}
        return service?.storage(voice).map{P.Storage(required:$0.required,free:$0.free)}
    }
    func installed(_ voice:String)->Bool {
        guard !busy,let service,let lease=service.acquireForReading(voice) else{return false}
        service.release(lease);return true
    }
    func maintenance()->ReaderNeuralRemovalOwner.Summary? {
        guard !busy else{return nil}
        return service?.maintenance()
    }
    func cleanupUnused(_ expected:Set<String>)->ReaderNeuralRemovalOwner.Outcome {
        guard !busy,let service else{return .blocked}
        return service.cleanupUnused(expected)
    }
    func remove(_ voice:String)->ReaderNeuralRemovalOwner.Outcome {
        guard !busy,let service else{return .blocked}
        return service.remove(voice)
    }
}

// Shared across navigation. Only approved voices get controls; no automatic
// downloads, and no UI-thread hashing or disk operations.
@MainActor final class ReaderNeuralInstallController:ObservableObject {
    typealias P=ReaderNeuralInstallPresentation
    static let shared=ReaderNeuralInstallController()
    private let worker=ReaderNeuralInstallWorker()
    let approved=Set(ReaderNeuralApprovedManifest.production().voices.keys)
    @Published private(set) var states:[String:P.State]=[:]
    @Published private(set) var selected:String?
    @Published private(set) var maintenance:ReaderNeuralRemovalOwner.Summary?
    @Published private(set) var maintenanceBusy=false
    @Published private(set) var maintenanceMessage:Int?
    private var initialized=false
    private var signal:ReaderNeuralStopSignal?
    private var task:Task<Void,Never>?
    private var generation=UUID()
    private init(){}
    func refresh() {
        guard !initialized,!approved.isEmpty else{return}
        initialized=true
        Task {
            let snapshot=await worker.initialize(approved)
            let summary=await worker.maintenance()
            selected=snapshot.0;states=snapshot.1;maintenance=summary
        }
    }
    private func set(_ voice:String,_ phase:P.Phase,done:Int64=0,total:Int64=0,storage:P.Storage?=nil){
        states[voice]=P.State(phase:phase,completed:done,total:total,storage:storage)
    }
    func cleanupUnused(_ expected:Set<String>) {
        guard task==nil,selected==nil,!maintenanceBusy,!expected.isEmpty,
              maintenance?.candidates==expected else{return}
        maintenanceBusy=true;maintenanceMessage=nil
        task=Task {
            let result=await worker.cleanupUnused(expected)
            maintenance=await worker.maintenance()
            for voice in approved {if var state=states[voice]{state.storage=await worker.storage(voice);states[voice]=state}}
            maintenanceMessage=result == .removed ? 7 : 6
            maintenanceBusy=false;task=nil
        }
    }
    func perform(_ voice:String,_ action:P.Action) {
        guard !maintenanceBusy,approved.contains(voice),let state=states[voice],state.actions.contains(action),
              selected==nil || selected==voice else{return}
        switch action {
        case .pause:signal?.pause();return
        case .cancel:
            if let signal {signal.cancel();return}
            guard task==nil else{return}
            selected=voice;set(voice,.removing)
            task=Task {
                let result=await worker.cancelPaused(voice)
                let space=await worker.storage(voice)
                maintenance=await worker.maintenance()
                if result == .cancelled || result == .notApproved {
                    let installed=await worker.installed(voice)
                    selected=nil;set(voice,installed ? .installed : .available,storage:space)
                }
                else {set(voice,.failed,storage:space)}
                task=nil
            }
            return
        case .remove:
            guard task==nil else{return}
            selected=voice;set(voice,.removing)
            task=Task {
                let result=await worker.remove(voice)
                let space=await worker.storage(voice)
                maintenance=await worker.maintenance()
                task=nil;selected=nil
                set(voice,(result == .removed || result == .retained) ? .available : .failed,storage:space)
            }
            return
        default:break
        }
        guard task==nil else{return}
        selected=voice
        let control=ReaderNeuralStopSignal()
        signal=control
        let token=UUID();generation=token
        set(voice,.downloading)
        task=Task {
            let result=await worker.install(voice,signal:control){[weak self] n,t in
                Task { @MainActor in
                    guard let self,self.generation==token,self.signal != nil else{return}
                    let next=P.State(phase:.downloading,completed:n,total:t)
                    if self.states[voice]?.percent != next.percent {self.states[voice]=next}
                }
            }
            signal=nil
            let space=await worker.storage(voice)
            maintenance=await worker.maintenance()
            let phase:P.Phase
            switch result {
            case .installed:phase = .installed
            case .paused:phase = .paused
            case .cancelled:phase = await worker.installed(voice) ? .installed : .available
            case .notApproved:phase = .blocked
            case .insufficientSpace:phase = .insufficientSpace
            default:phase = .failed
            }
            if phase != .paused && phase != .failed && phase != .insufficientSpace {selected=nil}
            let prior=states[voice]
            set(voice,phase,done:prior?.completed ?? 0,total:prior?.total ?? 0,storage:space)
            task=nil
        }
    }
    func pauseOnExit(){signal?.pause()}
}
