#if TIFLO_NEURAL_CANDIDATE && TIFLO_PHONON_LITERT_DIAGNOSTIC && canImport(MediaPipeTasksAudio)
import Foundation

enum ReaderNeuralPhononLiteRTAdapter {
    #if TIFLO_NEURAL_JOINT_DIAGNOSTIC || TIFLO_NEURAL_INTERNAL_BETA
    static func diagnosticPackages() -> [ReaderNeuralJointDiagnosticRegistry.Group] {
        typealias E = ReaderNeuralPhononLiteRTEngine
        return [.init(voices:E.voices.sorted().map { "phonon-en:" + $0 }, packages:[[
            .init(name:E.filename,bytes:Int64(E.bytes),sha:E.sha,source:E.source)
        ]])]
    }
    #endif
    private enum Failure: Error { case invalidLease, invalidHandle }
    static func adapters(_ manifest: ReaderNeuralApprovedManifest.Compiled) -> [ReaderNeuralNativeRuntimeOwner.Adapter] {
        typealias E = ReaderNeuralPhononLiteRTEngine
        let matches = manifest.packages.filter { id,pins in
            guard pins.count == 1, let pin = pins.first else { return false }
            return pin.version == id && pin.source == E.source && pin.artifact.name == E.filename &&
                pin.artifact.bytes == Int64(E.bytes) && pin.artifact.sha256 == E.sha
        }
        guard matches.count == 1, let id = matches.keys.first else { return [] }
        return E.voices.sorted().compactMap { name in
            let voice = "phonon-en:" + name
            guard let approved = manifest.voices[voice], approved == [id] else { return nil }
            let choice = ReaderNeuralReadingGate.Choice(voice:voice,packages:[id])
            return .init(runtime:.init(choice:choice,uses:[.reading,.preview,.audio,.daisy],offline:true),
                fragmentLimit:120,open:{ access in
                    guard Set(access.directories.keys) == choice.packages,let root = access.directories[id] else { return .failedClean(Failure.invalidLease) }
                    do { return .opened(try E(model:root.appendingPathComponent(E.filename))) }
                    catch { return .failedClean(error) }
                },render:{ raw,text,cancelled in
                    guard let handle = raw as? E else { throw Failure.invalidHandle }
                    return try handle.wav(text,voice:name,cancelled:cancelled)
                },close:{ raw in
                    guard let handle = raw as? E else { throw Failure.invalidHandle }
                    try handle.close()
                })
        }
    }
}
#endif
