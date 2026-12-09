import Foundation

// Single serialized owner per app-private package root. Not a UI object.
// Production approvals remain empty. Fixture transport is only for local tests.
final class ReaderNeuralInstallCoordinator {
    enum Stop { case proceed, pause, cancel }
    enum Outcome: Equatable { case notApproved, alreadyInstalled, installed, paused, cancelled, restartRequired, cleanupRequired }
    typealias Pin = ReaderNeuralCheckpoint.Pin
    typealias Transfer = (Pin, URL, ReaderNeuralTransferPolicy.Resume?, () -> Bool, (Int64,Int64) -> Void) async -> ReaderNeuralModelTransfer.Result
    private let root: URL
    private let approvals: [String:[Pin]]
    private let transport: Transfer
    private var running = false
    private init(root:URL, approvals:[String:[Pin]], transport:@escaping Transfer) {
        self.root = root; self.approvals = approvals; self.transport = transport
    }
    static func production(root:URL) -> ReaderNeuralInstallCoordinator {
        ReaderNeuralInstallCoordinator(root:root,approvals:[:]) { p,d,r,s,g in
            await ReaderNeuralModelTransfer.transfer(source:p.source,artifact:p.artifact,stage:d,resume:r,shouldPause:s,progress:g)
        }
    }
    static func fixture(root:URL,pins:[Pin],transport:@escaping Transfer) -> ReaderNeuralInstallCoordinator {
        ReaderNeuralInstallCoordinator(root:root,approvals:Dictionary(grouping:pins,by:{ $0.version }),transport:transport)
    }
    // Call on a single serialized worker; stop/progress must not reenter it.
    func run(version:String,stop:() -> Stop,progress:(Int64,Int64) -> Void) async -> Outcome {
        guard !running else { return .restartRequired }
        running = true
        defer { running = false }
        guard let pins = approvals[version],
              version.range(of:#"\A[a-z0-9][a-z0-9_-]{0,95}\z"#,options:.regularExpression) != nil,
              pins.allSatisfy({ $0.version == version && ReaderNeuralTransferPolicy.validSource($0.source) }),
              let total = ReaderNeuralModelVerifier.requiredBytes(pins.map(\.artifact)) else { return .notApproved }
        let artifacts = pins.map(\.artifact)
        let fm = FileManager.default
        let installed = root.appendingPathComponent("model-" + version,isDirectory:true)
        if fm.fileExists(atPath:installed.path) || (try? fm.destinationOfSymbolicLink(atPath:installed.path)) != nil {
            return ReaderNeuralModelVerifier.verify(installed,artifacts:artifacts) ? .alreadyInstalled : .restartRequired
        }
        let store = ReaderNeuralModelStore(root:root)
        var recovered: ReaderNeuralModelStore.Recovery?
        var recoveredPin: Pin?
        for pin in pins {
            if let r = store.recover(pin:pin,artifacts:artifacts) { recovered = r; recoveredPin = pin; break }
        }
        let stage: ReaderNeuralModelStore.Stage
        if let recovered { stage = recovered.stage }
        else {
            guard store.discardAbandonedStages(), ReaderNeuralCheckpoint.clear(root) else { return .cleanupRequired }
            if stop() == .cancel { return .cancelled }
            if stop() == .pause { return .restartRequired }
            guard let created = store.begin(version:version,artifacts:artifacts) else { return .restartRequired }
            stage = created
        }
        func discard(_ outcome: Outcome) -> Outcome {
            let removed = store.cancel(stage)
            let cleared = ReaderNeuralCheckpoint.clear(root)
            return removed && cleared ? outcome : .cleanupRequired
        }
        var done: Int64 = 0
        for pin in pins {
            if stop() == .cancel { return discard(.cancelled) }
            let file = stage.directory.appendingPathComponent(pin.artifact.name)
            let resume = pin == recoveredPin ? recovered?.resume : nil
            if resume == nil, let v = try? file.resourceValues(forKeys:[.isRegularFileKey,.isSymbolicLinkKey,.fileSizeKey]),
               v.isRegularFile == true, v.isSymbolicLink == false,
               v.fileSize.map({ Int64($0) }) == pin.artifact.bytes {
                done += pin.artifact.bytes
                progress(done,total)
                continue
            }
            if stop() == .pause && resume == nil { return discard(.restartRequired) }
            let before = done
            let result = await transport(pin,stage.directory,resume,{ stop() != .proceed }) { n,_ in
                if n >= 0 && n <= pin.artifact.bytes { progress(before+n,total) }
            }
            if stop() == .cancel { return discard(.cancelled) }
            switch result {
            case .complete:
                done += pin.artifact.bytes
                if !ReaderNeuralCheckpoint.clear(root) { return discard(.cleanupRequired) }
            case .interrupted(let checkpoint):
                guard let checkpoint else { return discard(.restartRequired) }
                let saved = ReaderNeuralCheckpoint.Saved(stageName:stage.directory.lastPathComponent,pin:pin,resume:checkpoint)
                return ReaderNeuralCheckpoint.save(root,saved,expected:pin) ? .paused : discard(.restartRequired)
            case .restartRequired: return discard(.restartRequired)
            }
        }
        if stop() == .cancel { return discard(.cancelled) }
        guard store.commit(stage) != nil else { return discard(.restartRequired) }
        return ReaderNeuralCheckpoint.clear(root) ? .installed : .cleanupRequired
    }
}
