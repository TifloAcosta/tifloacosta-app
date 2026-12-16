#if TIFLO_NEURAL_JOINT_DIAGNOSTIC || TIFLO_NEURAL_INTERNAL_BETA
import Foundation
import CryptoKit

// Unsigned, isolated app identity ONLY. These synthetic package identities
// are intentionally NOT license evidence or distribution approvals.
// Never create Approval records for the three unreviewed engines.
enum ReaderNeuralJointDiagnosticRegistry {
    struct File { let name:String;let bytes:Int64;let sha:String;let source:String }
    struct Group { let voices:[String];let packages:[[File]] }
    static func compile(base:ReaderNeuralApprovedManifest.Compiled,groups:[Group],expected:Set<String>)
        -> ReaderNeuralApprovedManifest.Compiled? {
        var voices=base.voices, packages=base.packages
        for group in groups {
            guard !group.voices.isEmpty,Set(group.voices).count==group.voices.count,
                !group.packages.isEmpty else { return nil }
            var ids:[String]=[]
            for files in group.packages {
                let artifacts=files.map{ReaderNeuralModelVerifier.Artifact(name:$0.name,bytes:$0.bytes,sha256:$0.sha)}
                guard ReaderNeuralModelVerifier.requiredBytes(artifacts) != nil,
                    files.allSatisfy({ReaderNeuralTransferPolicy.validSource($0.source) &&
                        $0.source.utf8.allSatisfy{$0>=33 && $0<=126}}) else {return nil}
                let sorted=files.sorted{$0.name<$1.name}
                let record="tiflo-neural-unsigned-joint-diagnostic-v1\n" + sorted.map {
                    [$0.name,String($0.bytes),$0.sha,$0.source].joined(separator:"\t")
                }.joined(separator:"\n")
                let id=SHA256.hash(data:Data(record.utf8)).map{String(format:"%02x",$0)}.joined()
                let pins=sorted.map{ReaderNeuralCheckpoint.Pin(version:id,source:$0.source,
                    artifact:.init(name:$0.name,bytes:$0.bytes,sha256:$0.sha))}
                guard !ids.contains(id), packages[id]==nil || packages[id]==pins else{return nil}
                packages[id]=pins; ids.append(id)
            }
            for voice in group.voices {
                guard voices[voice]==nil,expected.contains(voice) else{return nil}
                voices[voice]=ids
            }
        }
        guard Set(voices.keys)==expected,expected.count==98,
              Set(voices.values.flatMap{$0})==Set(packages.keys) else{return nil}
        return .init(voices:voices,packages:packages)
    }
    private struct Catalog:Decodable {
        struct Voice:Decodable {let id:String}
        let voices:[Voice]
    }
    static func manifest()->ReaderNeuralApprovedManifest.Compiled {
        let empty=ReaderNeuralApprovedManifest.Compiled(voices:[:],packages:[:])
        guard Bundle.main.bundleIdentifier=="com.tifloacosta.diagnostic.neuraljoint",
              let url=Bundle.main.url(forResource:"reader-neural-voice-catalog",withExtension:"json"),
              let data=try? Data(contentsOf:url),
              let catalog=try? JSONDecoder().decode(Catalog.self,from:data),
              catalog.voices.count==98,
              let base=ReaderNeuralApprovedManifest.compile(ReaderNeuralCandidateRegistry.developmentApprovals())
        else{return empty}
        let groups=ReaderNeuralMossAdapter.diagnosticPackages() +
            ReaderNeuralMagpieAdapter.diagnosticPackages() +
            ReaderNeuralPhononLiteRTAdapter.diagnosticPackages()
        return compile(base:base,groups:groups,expected:Set(catalog.voices.map(\.id))) ?? empty
    }
}
#endif
