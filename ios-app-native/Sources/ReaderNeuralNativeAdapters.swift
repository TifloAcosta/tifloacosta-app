import Foundation

typealias ReaderNeuralNativeRuntimeOwner = ReaderNeuralRuntimeOwner<ReaderNeuralVoiceInstaller.ReadingAccess, AnyObject>

// This registry is compiled, never populated from downloads, a catalog sample,
// a preference or a server response. Real entries require reviewed evidence.
enum ReaderNeuralNativeAdapters {
    static func production() -> [ReaderNeuralNativeRuntimeOwner.Adapter] {
        #if TIFLO_NEURAL_CANDIDATE
        return ReaderNeuralCandidateRegistry.adapters()
        #else
        return []
        #endif
    }
}
