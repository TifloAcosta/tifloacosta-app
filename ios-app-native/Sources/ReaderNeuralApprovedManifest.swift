import Foundation
#if canImport(CryptoKit)
import CryptoKit
#endif

// Only reviewed, compiled entries. Evidence hashes identify reviewed records,
// not a substitute for actually reviewing licenses, runtime and fidelity.
enum ReaderNeuralApprovedManifest {
    struct DataFile {
        let source:String
        let artifact:ReaderNeuralModelVerifier.Artifact
        let license:String
        let licenseEvidence:String
    }
    struct Package {let files:[DataFile]}
    struct Approval {
        let voice:String
        let packages:[Package]
        let runtimeEvidence:String
        let readingEvidence:String
        let distributionEvidence:String
        let offline:Bool
        let noAdditionalCost:Bool
    }
    struct Compiled {
        let voices:[String:[String]]
        let packages:[String:[ReaderNeuralCheckpoint.Pin]]
    }
    private static func hash(_ s:String)->Bool {s.range(of:#"\A[a-f0-9]{64}\z"#,options:.regularExpression) != nil}
    private static func token(_ s:String)->Bool {s.range(of:#"\A[A-Za-z0-9][A-Za-z0-9_.:+-]{0,255}\z"#,options:.regularExpression) != nil}
    private static func canonical(_ p:Package)->String? {
        guard ReaderNeuralModelVerifier.requiredBytes(p.files.map(\.artifact)) != nil,
              p.files.allSatisfy({f in ReaderNeuralTransferPolicy.validSource(f.source) && f.source.utf8.count<=4096 &&
                  f.source.utf8.allSatisfy({$0>=33 && $0<=126}) && token(f.license) && hash(f.licenseEvidence)})
        else{return nil}
        var record="tiflo-neural-package-v1\n"
        for f in p.files.sorted(by:{$0.artifact.name<$1.artifact.name}) {
            record += [f.artifact.name,String(f.artifact.bytes),f.artifact.sha256,f.source,f.license,f.licenseEvidence].joined(separator:"\t")+"\n"
        }
        return record
    }
    static func packageID(_ p:Package)->String? {
        guard let record=canonical(p) else{return nil}
        #if canImport(CryptoKit)
        return SHA256.hash(data:Data(record.utf8)).map{String(format:"%02x",$0)}.joined()
        #else
        return nil
        #endif
    }
    static func compile(_ approvals:[Approval])->Compiled? {
        var voices:[String:[String]]=[:],packages:[String:[ReaderNeuralCheckpoint.Pin]]=[:],identities:[String:String]=[:]
        for a in approvals {
            guard token(a.voice),voices[a.voice]==nil,!a.packages.isEmpty,a.offline,a.noAdditionalCost,
                  [a.runtimeEvidence,a.readingEvidence,a.distributionEvidence].allSatisfy(hash) else{return nil}
            var ids:[String]=[]
            for p in a.packages {
                guard let record=canonical(p),let id=packageID(p),!ids.contains(id),
                      identities[id]==nil || identities[id]==record else{return nil}
                identities[id]=record;ids.append(id)
                packages[id]=p.files.sorted(by:{$0.artifact.name<$1.artifact.name}).map{.init(version:id,source:$0.source,artifact:$0.artifact)}
            }
            voices[a.voice]=ids
        }
        return Compiled(voices:voices,packages:packages)
    }
    // No production approval until all evidence has been reviewed.
    static func production()->Compiled {
        #if TIFLO_NEURAL_SAFE_PUBLIC_18 && (TIFLO_NEURAL_SAFE_INTERNAL_BETA || TIFLO_NEURAL_SAFE_DIAGNOSTIC || TIFLO_NEURAL_INTERNAL_BETA || TIFLO_NEURAL_JOINT_DIAGNOSTIC || TIFLO_MOSS_DIAGNOSTIC || TIFLO_PHONON_LITERT_DIAGNOSTIC)
        #error("Public 1.8 must not mix incompatible review scopes or excluded engines")
        #elseif TIFLO_NEURAL_SAFE_PUBLIC_18
        return ReaderNeuralSafePublic18Registry.manifest()
        #elseif TIFLO_NEURAL_INTERNAL_BETA && TIFLO_NEURAL_JOINT_DIAGNOSTIC
        #error("Internal beta must not resolve the isolated diagnostic registry")
        #elseif TIFLO_NEURAL_SAFE_INTERNAL_BETA && (TIFLO_NEURAL_SAFE_DIAGNOSTIC || TIFLO_NEURAL_INTERNAL_BETA || TIFLO_NEURAL_JOINT_DIAGNOSTIC || TIFLO_MOSS_DIAGNOSTIC || TIFLO_PHONON_LITERT_DIAGNOSTIC)
        #error("Reviewed 86-voice internal beta must exclude diagnostics and postponed engines")
        #elseif TIFLO_NEURAL_SAFE_INTERNAL_BETA
        return ReaderNeuralSafeInternalRegistry.manifest()
        #elseif TIFLO_NEURAL_SAFE_DIAGNOSTIC && (TIFLO_NEURAL_INTERNAL_BETA || TIFLO_NEURAL_JOINT_DIAGNOSTIC || TIFLO_MOSS_DIAGNOSTIC || TIFLO_PHONON_LITERT_DIAGNOSTIC)
        #error("Safe diagnostic must exclude unreviewed engines and other release scopes")
        #elseif TIFLO_NEURAL_INTERNAL_BETA
        return ReaderNeuralInternalBetaRegistry.manifest()
        #elseif TIFLO_NEURAL_JOINT_DIAGNOSTIC || TIFLO_NEURAL_SAFE_DIAGNOSTIC
        return ReaderNeuralJointDiagnosticRegistry.manifest()
        #elseif TIFLO_NEURAL_CANDIDATE
        return compile(ReaderNeuralCandidateRegistry.developmentApprovals()) ?? Compiled(voices:[:],packages:[:])
        #else
        return compile([]) ?? Compiled(voices:[:],packages:[:])
        #endif
    }
}

