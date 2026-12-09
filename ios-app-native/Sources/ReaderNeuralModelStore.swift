import Foundation
#if canImport(Darwin)
import Darwin
#elseif canImport(Glibc)
import Glibc
#endif

// Private, versioned model data store. One owner per root, no other writers.
// Caller serializes operations and closes all staging handles before commit/cancel.
// No networking, model approval, activation or installed-version deletion.
final class ReaderNeuralModelStore {
    struct Stage: Hashable {
        let directory: URL
        fileprivate let version: String
    }
    private let root: URL
    private let fm = FileManager.default
    private var active: [Stage: [ReaderNeuralModelVerifier.Artifact]] = [:]
    init(root: URL) { self.root = root.standardizedFileURL }

    private func rootValid() -> Bool {
        guard root.isFileURL,
              let v = try? root.resourceValues(forKeys: [.isDirectoryKey, .isSymbolicLinkKey])
        else { return false }
        return v.isDirectory == true && v.isSymbolicLink == false
    }
    private func destination(_ version: String) -> URL {
        root.appendingPathComponent("model-" + version, isDirectory: true)
    }
    private func exists(_ url: URL) -> Bool {
        // lstat also detects a dangling symbolic link.
        var info = stat()
        return url.path.withCString { lstat($0, &info) } == 0
    }

    func begin(version: String, artifacts: [ReaderNeuralModelVerifier.Artifact]) -> Stage? {
        guard active.isEmpty, version.range(of: #"\A[a-z0-9][a-z0-9_-]{0,95}\z"#, options: .regularExpression) != nil,
              rootValid(), let bytes = ReaderNeuralModelVerifier.requiredBytes(artifacts),
              let values = try? root.resourceValues(forKeys: [.volumeAvailableCapacityKey]),
              let free = values.volumeAvailableCapacity, Int64(free) >= bytes,
              !exists(destination(version)) else { return nil }
        let directory = root.appendingPathComponent(".stage-" + UUID().uuidString.lowercased(), isDirectory: true)
        do {
            try fm.createDirectory(at: directory, withIntermediateDirectories: false)
            let stage = Stage(directory: directory, version: version)
            active[stage] = artifacts
            return stage
        } catch { return nil }
    }

    struct Recovery {
        let stage: Stage
        let resume: ReaderNeuralTransferPolicy.Resume
    }

    // Restore before abandoned-stage cleanup. Pin and full artifact list come
    // from the current approved manifest. All hashes are checked at commit.
    func recover(pin: ReaderNeuralCheckpoint.Pin,
                 artifacts: [ReaderNeuralModelVerifier.Artifact]) -> Recovery? {
        guard active.isEmpty, rootValid(),
              pin.version.range(of: #"\A[a-z0-9][a-z0-9_-]{0,95}\z"#, options: .regularExpression) != nil,
              let total = ReaderNeuralModelVerifier.requiredBytes(artifacts),
              artifacts.contains(where: { $0.name == pin.artifact.name &&
                  $0.bytes == pin.artifact.bytes && $0.sha256 == pin.artifact.sha256 }),
              !exists(destination(pin.version)),
              let saved = ReaderNeuralCheckpoint.load(root, expected: pin)
        else { return nil }
        let directory = root.appendingPathComponent(saved.stageName,isDirectory:true)
        let expected = Dictionary(uniqueKeysWithValues: artifacts.map { ($0.name,$0) })
        do {
            let entries = try fm.contentsOfDirectory(at:directory,includingPropertiesForKeys:nil)
            var present: Int64 = 0
            for file in entries {
                guard let a = expected[file.lastPathComponent] else { return nil }
                let size = a.name == pin.artifact.name ? saved.resume.offset : a.bytes
                let v = try file.resourceValues(forKeys:[.isRegularFileKey,.isSymbolicLinkKey,.fileSizeKey])
                guard v.isRegularFile == true, v.isSymbolicLink == false,
                      v.fileSize.map({ Int64($0) }) == size, size <= total - present
                else { return nil }
                present += size
            }
            let v = try root.resourceValues(forKeys:[.volumeAvailableCapacityKey])
            guard let free = v.volumeAvailableCapacity, Int64(free) >= total - present else { return nil }
            let stage = Stage(directory:directory,version:pin.version)
            active[stage] = artifacts
            return Recovery(stage:stage,resume:saved.resume)
        } catch { return nil }
    }

    func commit(_ stage: Stage) -> URL? {
        guard let artifacts = active[stage], rootValid(),
              !exists(destination(stage.version)),
              ReaderNeuralModelVerifier.verify(stage.directory, artifacts: artifacts)
        else { return nil }
        let target = destination(stage.version)
        // Same private root and single writer. Rename; never copy on failure.
        let result = stage.directory.path.withCString { source in
            target.path.withCString { dest in rename(source, dest) }
        }
        guard result == 0 else { return nil }
        active.removeValue(forKey: stage)
        return target
    }

    func cancel(_ stage: Stage) -> Bool {
        guard active[stage] != nil, rootValid(), removeStage(stage.directory) else { return false }
        active.removeValue(forKey: stage)
        return true
    }

    // Startup only, before beginning any transfer. Never touch model-*.
    func discardAbandonedStages() -> Bool {
        guard active.isEmpty, rootValid(),
              let entries = try? fm.contentsOfDirectory(at: root, includingPropertiesForKeys: nil)
        else { return false }
        var success = true
        for entry in entries where isStageName(entry.lastPathComponent) {
            if !removeStage(entry) { success = false }
        }
        return success
    }

    private func isStageName(_ name: String) -> Bool {
        name.range(of: #"\A\.stage-[a-f0-9]{8}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{12}\z"#,
                   options: .regularExpression) != nil
    }
    private func removeStage(_ url: URL) -> Bool {
        guard url.deletingLastPathComponent().standardizedFileURL.path == root.path,
              isStageName(url.lastPathComponent) else { return false }
        if !exists(url) { return true }
        do { try fm.removeItem(at: url); return true } catch { return false }
    }
}
