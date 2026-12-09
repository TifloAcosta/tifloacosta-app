import Foundation
#if canImport(Darwin)
import Darwin
#elseif canImport(Glibc)
import Glibc
#endif

// Persistent voice-to-immutable-package references. One serialized owner of
// the private root. Caller verifies approvals and installation before adding
// references. Never deletes model files.
enum ReaderNeuralPackageRegistry {
    struct Snapshot: Equatable {
        let references: [String:Set<String>]
    }
    enum State: Equatable {
        case missing, invalid, ready(Snapshot)
    }
    private struct Row: Codable {
        let id: String
        let packages: [String]
    }
    private struct Record: Codable {
        let schema: Int
        let voices: [Row]
    }
    private static let filename = "voice-packages.json"
    private static let maxMetadata = 1024 * 1024

    private static func digest(_ value: String) -> Bool {
        value.range(of: #"\A[a-f0-9]{64}\z"#,options:.regularExpression) != nil
    }
    private static func valid(_ snapshot: Snapshot) -> Bool {
        snapshot.references.allSatisfy { id, packages in
            id.range(of: #"\A[A-Za-z0-9][A-Za-z0-9_.:-]{0,255}\z"#,options:.regularExpression) != nil &&
            !packages.isEmpty && packages.allSatisfy(digest)
        }
    }
    private static func safeRoot(_ root: URL) -> Bool {
        guard root.isFileURL,
              let v = try? root.resourceValues(forKeys:[.isDirectoryKey,.isSymbolicLinkKey])
        else { return false }
        return v.isDirectory == true && v.isSymbolicLink == false
    }
    static func read(_ root:URL)->State {readFile(root,filename:filename)}
    static func readPending(_ root:URL)->State {readFile(root,filename:"pending-voice.json")}
    static func writePending(_ root:URL,expected:State,snapshot:Snapshot)->Bool {
        writeFile(root,expected:expected,snapshot:snapshot,filename:"pending-voice.json")
    }
    private static func readFile(_ root: URL,filename:String) -> State {
        guard safeRoot(root) else { return .invalid }
        let url = root.appendingPathComponent(filename)
        var info = stat()
        let status = url.path.withCString { lstat($0,&info) }
        if status != 0 { return errno == ENOENT ? .missing : .invalid }
        do {
            let v = try url.resourceValues(forKeys:[.isRegularFileKey,.isSymbolicLinkKey,.fileSizeKey])
            guard v.isRegularFile == true, v.isSymbolicLink == false,
                  let size = v.fileSize, size > 0, size <= maxMetadata else { return .invalid }
            let r = try JSONDecoder().decode(Record.self,from:Data(contentsOf:url))
            guard r.schema == 1 else { return .invalid }
            var references: [String:Set<String>] = [:]
            for row in r.voices {
                guard references[row.id] == nil, Set(row.packages).count == row.packages.count else { return .invalid }
                references[row.id] = Set(row.packages)
            }
            let s = Snapshot(references:references)
            return valid(s) ? .ready(s) : .invalid
        } catch { return .invalid }
    }

    // Never overwrite an invalid registry with an empty one.
    static func write(_ root:URL,expected:State,snapshot:Snapshot)->Bool {
        writeFile(root,expected:expected,snapshot:snapshot,filename:filename)
    }
    private static func writeFile(_ root: URL, expected: State, snapshot: Snapshot,filename:String) -> Bool {
        guard expected != .invalid, valid(snapshot), readFile(root,filename:filename) == expected else { return false }
        let rows = snapshot.references.keys.sorted().map { id in
            Row(id:id,packages:snapshot.references[id]!.sorted())
        }
        do {
            let data = try JSONEncoder().encode(Record(schema:1,voices:rows))
            guard data.count <= maxMetadata else { return false }
            try data.write(to:root.appendingPathComponent(filename),options:.atomic)
            return true
        } catch { return false }
    }

    // Missing or damaged metadata blocks deletion. Preserve references to
    // old versions, even when a new catalog no longer lists them.
    static func removable(_ state: State, verifiedInstalled: Set<String>,
                          leased: Set<String>, pending: Set<String>) -> Set<String>? {
        guard case .ready(let s) = state, valid(s),
              verifiedInstalled.union(leased).union(pending).allSatisfy(digest)
        else { return nil }
        let required = Set(s.references.values.flatMap { $0 })
        return verifiedInstalled.subtracting(required.union(leased).union(pending))
    }
}
