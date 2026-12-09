import Foundation

// The dedicated model worker serializes all registry operations and leases.
// Never run file verification or removal on the UI actor. All readers/install
// jobs must use one owner. No production approvals yet.
final class ReaderNeuralRemovalOwner {
    struct Lease: Hashable { fileprivate let token:UUID }
    enum Outcome: Equatable { case removed, retained, blocked, cleanupRequired }
    struct Summary: Equatable, Sendable {
        let occupied:Int64
        let reclaimable:Int64
        let candidates:Set<String>
    }
    private let root:URL
    private let known:[String:[ReaderNeuralModelVerifier.Artifact]]
    private var leases:[Lease:Set<String>] = [:]
    private init(root:URL,known:[String:[ReaderNeuralModelVerifier.Artifact]]) {
        self.root=root; self.known=known
    }
    static func production(root:URL) -> ReaderNeuralRemovalOwner {
        ReaderNeuralRemovalOwner(root:root,known:[:])
    }
    static func fixture(root:URL,known:[String:[ReaderNeuralModelVerifier.Artifact]]) -> ReaderNeuralRemovalOwner {
        ReaderNeuralRemovalOwner(root:root,known:known)
    }
    private func digest(_ id:String) -> Bool {
        id.range(of:#"\A[a-f0-9]{64}\z"#,options:.regularExpression) != nil
    }
    private func safeDirectory(_ url:URL) -> Bool {
        guard url.isFileURL, let v=try? url.resourceValues(forKeys:[.isDirectoryKey,.isSymbolicLinkKey])
        else { return false }
        return v.isDirectory == true && v.isSymbolicLink == false
    }
    private func directory(_ id:String) -> URL? {
        guard digest(id),known[id] != nil,safeDirectory(root) else { return nil }
        let packages=root.appendingPathComponent("packages",isDirectory:true)
        let packageRoot=packages.appendingPathComponent(id,isDirectory:true)
        guard safeDirectory(packages),safeDirectory(packageRoot) else { return nil }
        return packageRoot.appendingPathComponent("model-"+id,isDirectory:true)
    }
    private func verified(_ id:String) -> Bool {
        guard let dir=directory(id),let artifacts=known[id] else { return false }
        return ReaderNeuralModelVerifier.verify(dir,artifacts:artifacts)
    }
    func acquire(_ ids:Set<String>) -> Lease? {
        guard !ids.isEmpty,ids.allSatisfy(verified) else { return nil }
        return reserve(ids)
    }
    func reserve(_ ids:Set<String>) -> Lease? {
        guard !ids.isEmpty,ids.allSatisfy({digest($0) && known[$0] != nil}) else { return nil }
        let lease=Lease(token:UUID()); leases[lease]=ids; return lease
    }
    func release(_ lease:Lease) { leases.removeValue(forKey:lease) }

    // Only compiled, hash-verified immutable data is included. No directory
    // enumeration outside known package IDs, no double count of shared data.
    func summary()->Summary? {
        guard safeDirectory(root) else{return nil}
        var sizes:[String:Int64]=[:],occupied:Int64=0
        for id in known.keys {
            guard verified(id),let artifacts=known[id],let size=ReaderNeuralModelVerifier.requiredBytes(artifacts) else{continue}
            let (n,overflow)=occupied.addingReportingOverflow(size)
            guard !overflow else{return nil}
            occupied=n;sizes[id]=size
        }
        let state=ReaderNeuralPackageRegistry.read(root)
        let journal=ReaderNeuralPackageRegistry.readPending(root)
        guard state != .invalid,journal != .invalid else{return nil}
        var pending=Set<String>()
        if case .ready(let s)=journal {pending=Set(s.references.values.flatMap{$0})}
        let active=Set(leases.values.flatMap{$0})
        let candidates=ReaderNeuralPackageRegistry.removable(state,verifiedInstalled:Set(sizes.keys),leased:active,pending:pending) ?? []
        let reclaimable=candidates.reduce(Int64(0)){$0+(sizes[$1] ?? 0)}
        return Summary(occupied:occupied,reclaimable:reclaimable,candidates:candidates)
    }
    // Explicit confirmed maintenance only. Never delete on lease release,
    // start-up, a missing/corrupt registry, or an active install intent.
    func cleanupUnused(expected:Set<String>)->Outcome {
        let pending=ReaderNeuralPackageRegistry.readPending(root)
        guard pending != .invalid else{return .blocked}
        if case .ready(let s)=pending,!s.references.isEmpty{return .blocked}
        guard !expected.isEmpty,let current=summary(),current.candidates==expected else{return .blocked}
        for id in expected {
            guard let dir=directory(id),let artifacts=known[id],verified(id) else{return .cleanupRequired}
            do {
                for a in artifacts {try FileManager.default.removeItem(at:dir.appendingPathComponent(a.name))}
                guard try FileManager.default.contentsOfDirectory(atPath:dir.path).isEmpty else{return .cleanupRequired}
                try FileManager.default.removeItem(at:dir)
            } catch{return .cleanupRequired}
        }
        return .removed
    }
    // Persist references before cleanup. Unknown/damaged packages are retained.
    func removeVoice(_ voice:String) -> Outcome {
        let state=ReaderNeuralPackageRegistry.read(root)
        guard case .ready(let snapshot)=state,let ids=snapshot.references[voice] else { return .blocked }
        let active=Set(leases.values.flatMap{$0})
        var refs=snapshot.references; refs.removeValue(forKey:voice)
        let remaining=ReaderNeuralPackageRegistry.Snapshot(references:refs)
        guard let candidates=ReaderNeuralPackageRegistry.removable(.ready(remaining),verifiedInstalled:ids,leased:active,pending:[]),
              ReaderNeuralPackageRegistry.write(root,expected:state,snapshot:remaining) else { return .blocked }
        var retained=candidates.count != ids.count
        for id in candidates {
            guard let dir=directory(id),let artifacts=known[id],verified(id) else { retained=true; continue }
            do {
                for a in artifacts { try FileManager.default.removeItem(at:dir.appendingPathComponent(a.name)) }
                // Verified directory contains only expected files. Recheck
                // emptiness so an unexpected item is never recursively removed.
                guard try FileManager.default.contentsOfDirectory(atPath:dir.path).isEmpty else { return .cleanupRequired }
                try FileManager.default.removeItem(at:dir)
            } catch { return .cleanupRequired }
        }
        return retained ? .retained : .removed
    }
}
