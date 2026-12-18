#if TIFLO_MAGPIE_DIAGNOSTIC
import AVFoundation
import Foundation

// Candidate only. Does not authorize models. Tokenizer sources are fixed verified archive ranges.
// A reviewed compiled manifest and verified installer leases are mandatory.
enum ReaderNeuralMagpieAdapter {
    private struct Pin {
        let name: String
        let bytes: Int64
        let sha: String
        let source: String
    }
    private static let tts: [Pin] = [
        Pin(name: "magpie_tts_multilingual_357m.v2607.f16.gguf", bytes: 568663328, sha: "30d27551fc4a050e8095139f0185796024493373e83d49443c8ddba33c514e68", source: "https://huggingface.co/nvidia/magpie_tts_multilingual_357m/resolve/19806879b16d3f2ccf28fb112b1bcd16a3c7923e/magpie_tts_multilingual_357m.v2607.f16.gguf")
    ]
    private static let codec: [Pin] = [
        Pin(name: "nemo_nano_codec_22khz_1.89kbps_21.5fps.decoder.f16.gguf", bytes: 78823104, sha: "cc86d36d821a27cdc1d4ef600a3e2b0dabe76e88fcc2a8652d9543134c07ef2d", source: "https://huggingface.co/nvidia/nemo-nano-codec-22khz-1.89kbps-21.5fps/resolve/fc00890b604aa2de298d2641ffc6c5f6caf8c4d7/nemo_nano_codec_22khz_1.89kbps_21.5fps.decoder.f16.gguf")
    ]
    private static let tokenizer: [Pin] = [
        Pin(name: "05adc40366e149b69319acd4b28a4919_pt_br_prondict-v1.0.dict", bytes: 3580284, sha: "6492abc404db16bbad83dd9d7f9a60eb617699f0a3ff54b3be6184e14507b745", source: ReaderNeuralMagpieRange.source),
        Pin(name: "339da71c54b046f98cbcf38ef6d4ff67_hindi_phoneme_merged_phoneme_dict.dict", bytes: 7319864, sha: "3b50cc2c21cd8d34983d8492c91308e9db4a58c1194d6506fdbb2b97aead75fc", source: ReaderNeuralMagpieRange.source),
        Pin(name: "41913ebaa70342058574da74293b7630_magpie_tts_multilingual_357m.nemo.speakers.json", bytes: 68, sha: "36cdcf01ebc0afb506660ac71f2d0a211236374ad5c872d7d8d985a3f9f6ccaf", source: ReaderNeuralMagpieRange.source),
        Pin(name: "61d57a4ccb064d1e8e3d9f871c571932_heteronyms-052722", bytes: 1606, sha: "b701909aedf753172eff223950f8859cd4b9b4c80199cf0a6e9ac4a307c8f8ec", source: ReaderNeuralMagpieRange.source),
        Pin(name: "74b3e832fe914a569fcd42b51d06b2f1_ipa_dict_nv23.05.txt", bytes: 5419, sha: "252e8eaf60dfd891520759913dc8534393eebfa8d57192365f76f9229f294e9e", source: ReaderNeuralMagpieRange.source),
        Pin(name: "7dbc31751f224f2486090d59dc95b9f7_es_ES_nv230301.dict", bytes: 2230910, sha: "94c9a25bb359f733cd863c887d0112e7ae19a744b0333ef64b6a88e576428669", source: ReaderNeuralMagpieRange.source),
        Pin(name: "c5e4ec2af5a14ce294f4b9edcc936535_de_nv230119.heteronym", bytes: 44566, sha: "771cc585a574fd35bd14f4ce6108edf1e0e512a8dbc810db7de4c1165ba9d0ef", source: ReaderNeuralMagpieRange.source),
        Pin(name: "cf01ab5c48c84f3282ef7888263361e5_de_nv230119.dict", bytes: 4313907, sha: "5c7bbf3346ebd6dc57769b5cc805124215cb1bcc3b8174c4254e9e928c5d6094", source: ReaderNeuralMagpieRange.source),
        Pin(name: "dc7d60d6b15a4651b21c9ca2932b62c6_ipa_cmudict-0.7b_nv23.01.txt", bytes: 3093097, sha: "7ea5c4c2c59cc780748b24d4ab60bd689779c4ac4ea7e27c0a8c3e20f300c0fa", source: ReaderNeuralMagpieRange.source),
        Pin(name: "model_config.yaml", bytes: 8358, sha: "9577bfa4769981849feccd6a54d38425d81fff41ac16c282f60be97faf46ebe4", source: ReaderNeuralMagpieRange.source)
    ]
    private static let variants: [(Int32, String)] = [
        (0,"es"),(1,"en"),(2,"de"),(3,"fr"),(4,"it"),(3,"ko"),(4,"hi"),
        (1,"vi"),(4,"es"),(0,"pt-BR"),(0,"ar-MSA"),(0,"ar-AE"),(0,"ar-SA")
    ]
    #if TIFLO_NEURAL_JOINT_DIAGNOSTIC || TIFLO_NEURAL_INTERNAL_BETA || TIFLO_NEURAL_SAFE_DIAGNOSTIC || TIFLO_NEURAL_SAFE_INTERNAL_BETA || TIFLO_NEURAL_SAFE_PUBLIC_18
    static func diagnosticPackages() -> [ReaderNeuralJointDiagnosticRegistry.Group] {
        func pins(_ files:[Pin])->[ReaderNeuralJointDiagnosticRegistry.File] {
            files.map { .init(name:$0.name,bytes:$0.bytes,sha:$0.sha,source:$0.source) }
        }
        return [.init(voices: variants.map { "magpie:\($0.0):\($0.1)" }, packages: [pins(tts),pins(codec),pins(tokenizer)])]
    }
    #endif

    private enum Failure: Error { case invalidLease, unavailable, invalidAudio }
    private static func package(_ expected: [Pin], in manifest: ReaderNeuralApprovedManifest.Compiled) -> String? {
        let matches = manifest.packages.filter { id, actual in
            actual.count == expected.count &&
            Set(actual.map { $0.artifact.name }) == Set(expected.map { $0.name }) &&
            actual.allSatisfy { p in
                p.version == id && expected.contains { pin in
                    pin.name == p.artifact.name && pin.bytes == p.artifact.bytes &&
                    pin.sha == p.artifact.sha256 && pin.source == p.source
                }
            }
        }
        guard matches.count == 1 else { return nil }
        return matches.keys.first
    }
    private final class Cancellation {
        let check: () -> Bool
        init(_ check: @escaping () -> Bool) { self.check = check }
    }
    private final class Handle {
        var native: OpaquePointer?
        init(tts: URL, codec: URL, tokenizer: URL) throws {
            native = tts.path.withCString { t in
                codec.path.withCString { c in
                    tokenizer.path.withCString { d in tiflo_magpie_create(t,c,d) }
                }
            }
            guard native != nil else { throw Failure.unavailable }
        }
        func close() { if let native { tiflo_magpie_destroy(native); self.native = nil } }
        deinit { close() }
        func wav(_ text: String, language: String, speaker: Int32, cancelled: () -> Bool) throws -> Data {
            guard !cancelled() else { throw CancellationError() }
            guard let native, !text.isEmpty, !text.utf8.contains(0) else { throw Failure.unavailable }
            var data: UnsafePointer<UInt8>?
            var count = 0
            var rate: Int32 = 0
            let ok = withoutActuallyEscaping(cancelled) { check in
                let token = Cancellation(check)
                return withExtendedLifetime(token) {
                    text.withCString { t in language.withCString { l in
                        tiflo_magpie_render(native,t,l,speaker,{ raw in
                            guard let raw else { return true }
                            return Unmanaged<Cancellation>.fromOpaque(raw).takeUnretainedValue().check()
                        },Unmanaged.passUnretained(token).toOpaque(),&data,&count,&rate)
                    }}
                }
            }
            guard !cancelled() else { throw CancellationError() }
            guard ok == 1, let data, rate == 22_050, count > 0,
                  count % 2 == 0, count <= Int(rate) * 30 * 2 else { throw Failure.invalidAudio }
            // Copy and decode borrowed little-endian PCM before another native call.
            var samples = [Float]()
            samples.reserveCapacity(count/2)
            for i in stride(from: 0,to: count,by: 2) {
                let bits = UInt16(data[i]) | (UInt16(data[i+1]) << 8)
                samples.append(Float(Int16(bitPattern: bits))/32768)
            }
            guard let src = AVAudioFormat(standardFormatWithSampleRate: Double(rate),channels: 1),
                  let dst = AVAudioFormat(standardFormatWithSampleRate: 24_000,channels: 1),
                  let converter = AVAudioConverter(from: src,to: dst),
                  let input = AVAudioPCMBuffer(pcmFormat: src,frameCapacity: AVAudioFrameCount(samples.count)),
                  let channel = input.floatChannelData?[0],
                  let output = AVAudioPCMBuffer(pcmFormat: dst,frameCapacity: 720_032) else { throw Failure.invalidAudio }
            input.frameLength = AVAudioFrameCount(samples.count)
            samples.withUnsafeBufferPointer { if let base = $0.baseAddress { channel.update(from: base,count: $0.count) } }
            var provided = false
            var error: NSError?
            let status = converter.convert(to: output,error: &error) { _, flag in
                if provided { flag.pointee = .endOfStream; return nil }
                provided = true; flag.pointee = .haveData; return input
            }
            guard !cancelled() else { throw CancellationError() }
            guard status != .error,error == nil,(1...720_000).contains(Int(output.frameLength)),
                  let pcm = output.floatChannelData?[0] else { throw Failure.invalidAudio }
            samples = Array(UnsafeBufferPointer(start: pcm,count: Int(output.frameLength)))
            guard samples.allSatisfy(\.isFinite), let peak = samples.map({abs($0)}).max(),
                  peak > 0.0001 else { throw Failure.invalidAudio }
            if peak > 0.95 { samples = samples.map { $0 * (0.95 / peak) } }
            var wav = ReaderLocalPCM(limit: 1_440_044)
            try wav.append(samples,cancelled: cancelled)
            return try wav.finish(cancelled: cancelled)
        }
    }
    static func adapters(_ manifest: ReaderNeuralApprovedManifest.Compiled) -> [ReaderNeuralNativeRuntimeOwner.Adapter] {
        guard let ttsID = package(tts,in: manifest), let codecID = package(codec,in: manifest),
              let tokenizerID = package(tokenizer,in: manifest) else { return [] }
        let required = Set([ttsID,codecID,tokenizerID])
        guard required.count == 3 else { return [] }
        return variants.compactMap { speaker, language in
            let voice = "magpie:\(speaker):\(language)"
            guard let approved = manifest.voices[voice], approved.count == 3, Set(approved) == required else { return nil }
            let choice = ReaderNeuralReadingGate.Choice(voice: voice,packages: required)
            return .init(runtime: .init(choice: choice,uses: [.reading,.preview,.audio,.daisy],offline: true),
                         fragmentLimit: 120,open: { access in
                guard Set(access.directories.keys) == required,
                      let t = access.directories[ttsID],let c = access.directories[codecID],
                      let d = access.directories[tokenizerID] else { return .failedClean(Failure.invalidLease) }
                do {
                    return .opened(try Handle(tts: t.appendingPathComponent(tts[0].name),
                                              codec: c.appendingPathComponent(codec[0].name),tokenizer: d))
                } catch { return .failedClean(error) }
            },render: { raw,text,cancelled in
                guard let handle = raw as? Handle else { throw Failure.unavailable }
                return try handle.wav(ReaderNeuralTextFragments.magpieSpokenText(text),language: language,speaker: speaker,cancelled: cancelled)
            },close: { raw in
                guard let handle = raw as? Handle else { throw Failure.unavailable }
                handle.close()
            })
        }
    }
}
#endif

