import Foundation

// Pure plan; package IDs are SHA-256 digests of canonical manifests, not
// engine names. Input must come from the approved, serialized coordinator.
// This component does not install, approve or remove any files.
enum ReaderNeuralPackagePlanner {
    struct Package { let id: String; let bytes: Int64 }
    struct Voice { let id: String; let packages: [String] }
    struct Plan: Equatable {
        let download: Set<String>
        let reuse: Set<String>
        let additionalBytes: Int64
        let removable: Set<String>
    }
    static func plan(packages: [Package], voices: [Voice], selected: Set<String>,
                     verifiedInstalled: Set<String>, leased: Set<String>, pending: Set<String>) -> Plan? {
        var byId: [String: Package] = [:]
        for p in packages {
            guard p.id.range(of: #"\A[a-f0-9]{64}\z"#, options: .regularExpression) != nil,
                  p.bytes > 0, byId[p.id] == nil else { return nil }
            byId[p.id] = p
        }
        var byVoice: [String: Voice] = [:]
        for v in voices {
            guard !v.id.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty,
                  byVoice[v.id] == nil, !v.packages.isEmpty,
                  Set(v.packages).count == v.packages.count,
                  v.packages.allSatisfy({ byId[$0] != nil }) else { return nil }
            byVoice[v.id] = v
        }
        guard selected.allSatisfy({ byVoice[$0] != nil }),
              verifiedInstalled.union(leased).union(pending).allSatisfy({ byId[$0] != nil })
        else { return nil }
        let required = Set(selected.flatMap { byVoice[$0]!.packages })
        let download = required.subtracting(verifiedInstalled)
        var bytes: Int64 = 0
        for id in download {
            let (total, overflow) = bytes.addingReportingOverflow(byId[id]!.bytes)
            guard !overflow else { return nil }
            bytes = total
        }
        let removable = verifiedInstalled.subtracting(required.union(leased).union(pending))
        return Plan(download:download,reuse:required.intersection(verifiedInstalled),
                    additionalBytes:bytes,removable:removable)
    }
}
