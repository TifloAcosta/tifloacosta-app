#if TIFLO_NEURAL_SAFE_INTERNAL_BETA
import Foundation
import CryptoKit

// Dedicated provision for an internal, reviewed 1.7.3 candidate. No build
// currently enables this flag or supplies the required reviewed evidence.
// Reuse the exact tested package shapes, never the diagnostic package IDs.
// The distribution workflow must independently enforce the internal group,
// reviewed evidence integrity, version, fresh build number and user approval.
enum ReaderNeuralSafeInternalRegistry {
    private struct LicenseReview: Decodable {
        let license: String
        let evidenceSHA256: String
    }
    private struct EngineReview: Decodable {
        let status: String
        let runtimeEvidence: String
        let readingEvidence: String
        let distributionEvidence: String
        let additionalPackageLicenses: [LicenseReview]
    }
    private struct ScopeReview: Decodable {
        let status: String
        let evidenceSHA256: String
    }
    private struct Review: Decodable {
        let schema: Int
        let version: String
        let scope: String
        let group: String
        let engines: [String:EngineReview]
        let scopeReviews: [String:ScopeReview]
        let catalogSHA256: String
        let diagnosticCommit: String
        let diagnosticRun: Int64
    }
    private struct Catalog: Decodable {
        struct Voice: Decodable { let id: String }
        let voices: [Voice]
    }
    private static let counts = ["kokoro":50, "supertonic3":19,
                                 "kitten-pico-es":4, "magpie":13]
    private static let requiredScopeReviews: Set<String> = ["retainedNativeLinkage", "retainedLicenseNotices", "excludedEngineAbsence", "retainedRuntimeScope"]
    private static let additionalLicenses: [String:[String]] = [
        "magpie":["NVIDIA-Open-Model-License","NVIDIA-Open-Model-License","NVIDIA-Open-Model-License"]
    ]
    private static func digest(_ value: String)->Bool {
        value.count == 64 && value.utf8.count == 64 &&
        value.utf8.allSatisfy{ (48...57).contains($0) || (97...102).contains($0) } &&
        Set(value).count > 1
    }
    private static func engine(_ voice: String)->String {
        voice.split(separator:":").first.map(String.init) ?? ""
    }

    static func manifest()->ReaderNeuralApprovedManifest.Compiled {
        let empty = ReaderNeuralApprovedManifest.Compiled(voices:[:],packages:[:])
        guard Bundle.main.bundleIdentifier == "com.tifloacosta.app",
              Bundle.main.object(forInfoDictionaryKey:"CFBundleShortVersionString") as? String == "1.7.3",
              let approvalURL = Bundle.main.url(forResource:"reader-neural-safe-internal-evidence",withExtension:"json"),
              let data = try? Data(contentsOf:approvalURL), data.count <= 64 * 1024,
              let review = try? JSONDecoder().decode(Review.self,from:data),
              review.schema == 1, review.version == "1.7.3", review.scope == "internal-testflight-86",
              review.group == "Probadores TifloAcosta", Set(review.engines.keys) == Set(counts.keys),
              review.diagnosticCommit == "0b70ddc94f464a3261f52a84cf23c6a618cd5cf4", review.diagnosticRun == 50017483475,
              Set(review.scopeReviews.keys) == requiredScopeReviews,
              review.scopeReviews.values.allSatisfy({ $0.status == "reviewed-internal" && digest($0.evidenceSHA256) }),
              let catalogURL = Bundle.main.url(forResource:"reader-neural-voice-catalog",withExtension:"json"),
              let catalogData = try? Data(contentsOf:catalogURL),
              SHA256.hash(data:catalogData).map({String(format:"%02x",$0)}).joined() == review.catalogSHA256,
              let catalog = try? JSONDecoder().decode(Catalog.self,from:catalogData),
              catalog.voices.count == 86
        else { return empty }
        let expected = Set(catalog.voices.map(\.id))
        guard expected.count == 86,
              Dictionary(grouping:expected,by:engine).mapValues({$0.count}) == counts
        else { return empty }

        for (name,row) in review.engines {
            let licenses = additionalLicenses[name] ?? []
            guard row.status == "reviewed-internal",
                  [row.runtimeEvidence,row.readingEvidence,row.distributionEvidence].allSatisfy(digest),
                  row.additionalPackageLicenses.map(\.license) == licenses,
                  row.additionalPackageLicenses.allSatisfy({digest($0.evidenceSHA256)})
            else { return empty }
        }
        var records: [ReaderNeuralApprovedManifest.Approval] = []
        func make(_ voice: String,_ packages: [ReaderNeuralApprovedManifest.Package])->ReaderNeuralApprovedManifest.Approval? {
            guard let evidence = review.engines[engine(voice)], expected.contains(voice) else {return nil}
            return .init(voice:voice,packages:packages,runtimeEvidence:evidence.runtimeEvidence,
                         readingEvidence:evidence.readingEvidence,distributionEvidence:evidence.distributionEvidence,
                         offline:true,noAdditionalCost:true)
        }
        for tested in ReaderNeuralCandidateRegistry.developmentApprovals() {
            // Keep the exact artifact pins and pre-existing per-file license
            // evidence. Replace outdated diagnostic-only review records with
            // the independent review explicitly required for this beta.
            guard additionalLicenses[engine(tested.voice)] == nil,
                  tested.offline,tested.noAdditionalCost,
                  let record = make(tested.voice,tested.packages) else {return empty}
            records.append(record)
        }
        let groups = ReaderNeuralMagpieAdapter.diagnosticPackages()
        for group in groups {
            guard let first = group.voices.first,
                  group.voices.allSatisfy({engine($0) == engine(first)}),
                  let evidence = review.engines[engine(first)],
                  evidence.additionalPackageLicenses.count == group.packages.count
            else { return empty }
            let packages = zip(group.packages,evidence.additionalPackageLicenses).map { pair in
                ReaderNeuralApprovedManifest.Package(files:pair.0.map { file in
                    .init(source:file.source,
                          artifact:.init(name:file.name,bytes:file.bytes,sha256:file.sha),
                          license:pair.1.license,licenseEvidence:pair.1.evidenceSHA256)
                })
            }
            for voice in group.voices {
                guard let record = make(voice,packages) else {return empty}
                records.append(record)
            }
        }
        guard records.count == 86, Set(records.map(\.voice)) == expected,
              let result = ReaderNeuralApprovedManifest.compile(records),
              result.voices.count == 86,Set(result.voices.keys) == expected
        else { return empty }
        return result
    }
}
#endif
