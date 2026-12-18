import Foundation

#if TIFLO_NEURAL_SAFE_INTERNAL_BETA || TIFLO_NEURAL_SAFE_DIAGNOSTIC || TIFLO_NEURAL_SAFE_PUBLIC_18
import CryptoKit

// The OpenRAIL-M license requires downstream agreement to the use restrictions.
// The acceptance is scoped to the exact packaged license; a changed document
// cannot silently inherit a prior acceptance. No personal data is transmitted.
enum ReaderNeuralSupertonicTerms {
    static let digest = "0d944a9110fed9a9602d60e0423a272903e7bd21ab060490774efc77c2275e9f"
    static let acceptanceKey = "reader-neural-supertonic-agreed-license-sha256"
    static func applies(_ voice: String) -> Bool { voice.hasPrefix("supertonic3:") }
    static func checkedText(bundle: Bundle = .main) -> String? {
        guard let url = bundle.url(forResource: "supertonic-openrail-m", withExtension: "txt"),
              let bytes = try? Data(contentsOf: url), bytes.count == 15007,
              SHA256.hash(data: bytes).map({String(format:"%02x",$0)}).joined() == digest
        else { return nil }
        return String(data: bytes, encoding: .utf8)
    }
    static func accepted(defaults: UserDefaults = .standard, bundle: Bundle = .main) -> Bool {
        defaults.string(forKey: acceptanceKey) == digest && checkedText(bundle: bundle) != nil
    }
    @discardableResult
    static func accept(defaults: UserDefaults = .standard, bundle: Bundle = .main) -> Bool {
        guard checkedText(bundle: bundle) != nil else { return false }
        defaults.set(digest, forKey: acceptanceKey)
        return true
    }
    static func permitted(_ voice: String) -> Bool { !applies(voice) || accepted() }
}
#endif

// Dedicated serialized model worker owns this instance. Never use on the UI
// actor. All package work for one private root goes through this owner.
final class ReaderNeuralVoiceInstaller {
    typealias Pin=ReaderNeuralCheckpoint.Pin
    typealias C=ReaderNeuralInstallCoordinator
    enum Outcome: Equatable {case notApproved,installed,paused,cancelled,restartRequired,cleanupRequired,insufficientSpace}
    private let root:URL
    private let voices:[String:[String]]
    private let packages:[String:[Pin]]
    private let transport:C.Transfer
    private let availableBytes:()->Int64?
    private let owner:ReaderNeuralRemovalOwner
    private var running=false
    private init(root:URL,voices:[String:[String]],packages:[String:[Pin]],availableBytes:@escaping ()->Int64?,transport:@escaping C.Transfer) {
        self.root=root;self.voices=voices;self.packages=packages;self.transport=transport;self.availableBytes=availableBytes
        self.owner=ReaderNeuralRemovalOwner.fixture(root:root,known:packages.mapValues{$0.map(\.artifact)})
    }
    private static func capacity(_ root:URL)->Int64? {
        (try? root.resourceValues(forKeys:[.volumeAvailableCapacityKey]))?.volumeAvailableCapacity.map(Int64.init)
    }
    static func production(root:URL)->ReaderNeuralVoiceInstaller {
        let manifest=ReaderNeuralApprovedManifest.production()
        return ReaderNeuralVoiceInstaller(root:root,voices:manifest.voices,packages:manifest.packages,availableBytes:{capacity(root)}) {p,d,r,s,g in
            await ReaderNeuralModelTransfer.transfer(source:p.source,artifact:p.artifact,stage:d,resume:r,shouldPause:s,progress:g)
        }
    }
    static func fixture(root:URL,voices:[String:[String]],packages:[String:[Pin]],availableBytes:(()->Int64?)?=nil,transport:@escaping C.Transfer)->ReaderNeuralVoiceInstaller {
        ReaderNeuralVoiceInstaller(root:root,voices:voices,packages:packages,availableBytes:availableBytes ?? {capacity(root)},transport:transport)
    }
    private func digest(_ id:String)->Bool {id.range(of:#"\A[a-f0-9]{64}\z"#,options:.regularExpression) != nil}
    private func safeDirectory(_ url:URL)->Bool {
        guard url.isFileURL,let v=try? url.resourceValues(forKeys:[.isDirectoryKey,.isSymbolicLinkKey]) else{return false}
        return v.isDirectory==true && v.isSymbolicLink==false
    }
    private func packageRoot(_ id:String)->URL? {
        guard digest(id),safeDirectory(root) else{return nil}
        let fm=FileManager.default
        let parent=root.appendingPathComponent("packages",isDirectory:true)
        let dir=parent.appendingPathComponent(id,isDirectory:true)
        do {
            for path in [parent,dir] {
                if !fm.fileExists(atPath:path.path) {try fm.createDirectory(at:path,withIntermediateDirectories:false)}
                guard safeDirectory(path) else{return nil}
            }
            return dir
        } catch{return nil}
    }
    // Count only verified installed data and identity-checked staged bytes.
    // Preflight never mutates disk.
    private func needed(_ ids:[String],sizes:[String:Int64])->Int64? {
        let fm=FileManager.default
        func exists(_ u:URL)->Bool {fm.fileExists(atPath:u.path) || (try? fm.destinationOfSymbolicLink(atPath:u.path)) != nil}
        let parent=root.appendingPathComponent("packages",isDirectory:true)
        guard safeDirectory(root),!exists(parent) || safeDirectory(parent) else{return nil}
        var required:Int64=0
        for id in ids {
            let dir=parent.appendingPathComponent(id,isDirectory:true)
            guard let pins=packages[id],let size=sizes[id] else{return nil}
            let artifacts=pins.map(\.artifact)
            var present:Int64=0
            if exists(dir){
                guard safeDirectory(dir) else{return nil}
                let installed=dir.appendingPathComponent("model-"+id,isDirectory:true)
                if exists(installed){
                    guard ReaderNeuralModelVerifier.verify(installed,artifacts:artifacts) else{return nil}
                    present=size
                }else{
                    let store=ReaderNeuralModelStore(root:dir)
                    for pin in pins{
                        guard let recovered=store.recover(pin:pin,artifacts:artifacts) else{continue}
                        guard let files=try? fm.contentsOfDirectory(at:recovered.stage.directory,includingPropertiesForKeys:[.fileSizeKey]) else{return nil}
                        for file in files{
                            guard let values=try? file.resourceValues(forKeys:[.fileSizeKey]),let count=values.fileSize,
                                  count>=0,Int64(count)<=size-present else{return nil}
                            present+=Int64(count)
                        }
                        break
                    }
                }
            }
            let (next,overflow)=required.addingReportingOverflow(size-present)
            guard !overflow else{return nil}
            required=next
        }
        return required
    }
    // Read-only estimate, calculated on the serialized worker, not the UI.
    func storage(_ voice:String)->(required:Int64,free:Int64)? {
        guard !running,let ids=voices[voice],!ids.isEmpty,Set(ids).count==ids.count else{return nil}
        var sizes:[String:Int64]=[:]
        for id in ids {
            guard digest(id),let pins=packages[id],pins.allSatisfy({$0.version==id && ReaderNeuralTransferPolicy.validSource($0.source)}),
                  let bytes=ReaderNeuralModelVerifier.requiredBytes(pins.map(\.artifact)) else{return nil}
            sizes[id]=bytes
        }
        guard let required=needed(ids,sizes:sizes),let free=availableBytes(),free>=0 else{return nil}
        return (required,free)
    }
    // The intent does not approve files. Revalidate it against compiled pins.
    func pending()->ReaderNeuralPackageRegistry.State {
        let record=ReaderNeuralPackageRegistry.readPending(root)
        guard case .ready(let snapshot)=record else{return record}
        guard snapshot.references.count<=1,snapshot.references.allSatisfy({voice,ids in
            voices[voice].map{Set($0)}==ids
        }) else{return .invalid}
        return record
    }
    private func clearPending()->Bool {
        let state=pending()
        return state != .invalid && ReaderNeuralPackageRegistry.writePending(root,expected:state,snapshot:.init(references:[:]))
    }
    func install(_ voice:String,stop:()->C.Stop,progress:(Int64,Int64)->Void) async->Outcome {
        guard !running else{return .restartRequired}
        #if TIFLO_NEURAL_SAFE_INTERNAL_BETA || TIFLO_NEURAL_SAFE_DIAGNOSTIC || TIFLO_NEURAL_SAFE_PUBLIC_18
        guard ReaderNeuralSupertonicTerms.permitted(voice) else{return .notApproved}
        #endif
        running=true;defer{running=false}
        guard let ids=voices[voice],!ids.isEmpty,Set(ids).count==ids.count,
              voice.range(of:#"\A[A-Za-z0-9][A-Za-z0-9_.:-]{0,255}\z"#,options:.regularExpression) != nil else{return .notApproved}
        var sizes:[String:Int64]=[:],total:Int64=0
        for id in ids {
            guard digest(id),let pins=packages[id],pins.allSatisfy({$0.version==id && ReaderNeuralTransferPolicy.validSource($0.source)}),
                  let bytes=ReaderNeuralModelVerifier.requiredBytes(pins.map(\.artifact)) else{return .notApproved}
            let (n,overflow)=total.addingReportingOverflow(bytes)
            guard !overflow else{return .notApproved}
            total=n;sizes[id]=bytes
        }
        var state=ReaderNeuralPackageRegistry.read(root)
        guard state != .invalid else{return .cleanupRequired}
        let journal=pending()
        guard journal != .invalid else{return .cleanupRequired}
        if case .ready(let snapshot)=journal,!snapshot.references.isEmpty,Set(snapshot.references.keys) != [voice] {return .restartRequired}
        guard let required=needed(ids,sizes:sizes),let free=availableBytes() else{return .cleanupRequired}
        guard free>=required else{return .insufficientSpace}
        // Initialize an empty registry only on a fresh package root. If
        // metadata is missing with existing packages, never guess ownership.
        let packageParent=root.appendingPathComponent("packages",isDirectory:true)
        if state == .missing,!FileManager.default.fileExists(atPath:packageParent.path),
           (try? FileManager.default.destinationOfSymbolicLink(atPath:packageParent.path)) == nil {
            let empty=ReaderNeuralPackageRegistry.Snapshot(references:[:])
            guard ReaderNeuralPackageRegistry.write(root,expected:state,snapshot:empty) else{return .cleanupRequired}
            state = .ready(empty)
        }
        guard ReaderNeuralPackageRegistry.writePending(root,expected:journal,snapshot:.init(references:[voice:Set(ids)]))
        else{return .cleanupRequired}
        guard let lease=owner.reserve(Set(ids)) else{return .notApproved}
        defer{owner.release(lease)}
        var done:Int64=0
        for id in ids {
            switch stop(){
            case .cancel:return cancelPendingInternal(ids)
            case .pause:return .paused
            case .proceed:break
            }
            guard let dir=packageRoot(id) else{return .cleanupRequired}
            let coordinator=C.fixture(root:dir,pins:packages[id]!,transport:transport)
            let before=done
            let result=await coordinator.run(version:id,stop:stop){n,_ in progress(before+n,total)}
            switch result {
            case .installed,.alreadyInstalled:done+=sizes[id]!;progress(done,total)
            case .paused:return .paused
            case .cancelled:return cancelPendingInternal(ids)
            case .cleanupRequired:return .cleanupRequired
            default:return .restartRequired
            }
        }
        switch stop(){
        case .cancel:return cancelPendingInternal(ids)
        case .pause:return .paused
        case .proceed:break
        }
        var refs:[String:Set<String>]=[:]
        if case .ready(let snapshot)=state{refs=snapshot.references}
        refs[voice]=Set(ids)
        return ReaderNeuralPackageRegistry.write(root,expected:state,snapshot:.init(references:refs)) && clearPending() ? .installed : .cleanupRequired
    }
    // Only the serialized transaction owner can remove its staging.
    // Never delete verified immutable packages, including unreferenced ones.
    private func cancelPendingInternal(_ ids:[String])->Outcome {
        let fm=FileManager.default
        let parent=root.appendingPathComponent("packages",isDirectory:true)
        func exists(_ url:URL)->Bool {
            fm.fileExists(atPath:url.path) || (try? fm.destinationOfSymbolicLink(atPath:url.path)) != nil
        }
        guard safeDirectory(root) else{return .cleanupRequired}
        if !exists(parent){return clearPending() ? .cancelled : .cleanupRequired}
        guard safeDirectory(parent) else{return .cleanupRequired}
        var ok=true
        for id in ids {
            guard digest(id) else{return .cleanupRequired}
            let dir=parent.appendingPathComponent(id,isDirectory:true)
            if !exists(dir){continue}
            guard safeDirectory(dir) else{return .cleanupRequired}
            if !ReaderNeuralModelStore(root:dir).discardAbandonedStages() || !ReaderNeuralCheckpoint.clear(dir){ok=false}
        }
        return ok && clearPending() ? .cancelled : .cleanupRequired
    }
    func cancelPaused(_ voice:String)->Outcome {
        guard !running else{return .restartRequired}
        let journal=pending()
        guard journal != .invalid else{return .cleanupRequired}
        guard let ids=voices[voice],case .ready(let snapshot)=journal,snapshot.references[voice]==Set(ids) else{return .notApproved}
        return cancelPendingInternal(ids)
    }
    func maintenance()->ReaderNeuralRemovalOwner.Summary? {
        guard !running,pending() != .invalid else{return nil}
        return owner.summary()
    }
    func cleanupUnused(_ expected:Set<String>)->ReaderNeuralRemovalOwner.Outcome {
        guard !running,pending() != .invalid else{return .blocked}
        return owner.cleanupUnused(expected:expected)
    }
    func remove(_ voice:String)->ReaderNeuralRemovalOwner.Outcome {
        guard !running else{return .blocked}
        let journal=pending()
        guard journal != .invalid else{return .blocked}
        if case .ready(let snapshot)=journal,!snapshot.references.isEmpty{return .blocked}
        return owner.removeVoice(voice)
    }
    // An adapter obtains only the verified model directories, and only while
    // holding a lease from this same installer. Never pass arbitrary paths.
    struct ReadingAccess {
        fileprivate let lease:ReaderNeuralRemovalOwner.Lease
        let directories:[String:URL]
    }
    func acquireReadingAccess(_ voice:String,expectedPackages:Set<String>)->ReadingAccess? {
        guard pending() != .invalid,
              let lease=acquireForReading(voice,expectedPackages:expectedPackages) else{return nil}
        let directories=Dictionary(uniqueKeysWithValues:expectedPackages.map{id in
            (id,root.appendingPathComponent("packages",isDirectory:true)
                .appendingPathComponent(id,isDirectory:true)
                .appendingPathComponent("model-"+id,isDirectory:true))
        })
        return ReadingAccess(lease:lease,directories:directories)
    }
    // Call only after all native handles have been closed successfully.
    func releaseReadingAccess(_ access:ReadingAccess){release(access.lease)}
    // Compare the persisted package identity again inside the serialized owner.
    // A prior UI or runtime snapshot cannot authorize a different installation.
    func acquireForReading(_ voice:String,expectedPackages:Set<String>)->ReaderNeuralRemovalOwner.Lease? {
        guard !expectedPackages.isEmpty,let ids=voices[voice],Set(ids)==expectedPackages else{return nil}
        return acquireForReading(voice)
    }
    func acquireForReading(_ voice:String)->ReaderNeuralRemovalOwner.Lease? {
        #if TIFLO_NEURAL_SAFE_INTERNAL_BETA || TIFLO_NEURAL_SAFE_DIAGNOSTIC || TIFLO_NEURAL_SAFE_PUBLIC_18
        guard ReaderNeuralSupertonicTerms.permitted(voice) else{return nil}
        #endif
        guard !running,let ids=voices[voice],case .ready(let s)=ReaderNeuralPackageRegistry.read(root),
              s.references[voice]==Set(ids) else{return nil}
        return owner.acquire(Set(ids))
    }
    func release(_ lease:ReaderNeuralRemovalOwner.Lease){owner.release(lease)}
}

