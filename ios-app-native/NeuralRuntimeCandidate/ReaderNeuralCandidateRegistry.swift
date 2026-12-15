import Foundation
import CryptoKit
import ZIPFoundation

// Only compiled candidate build can link this provider. Approval remains
// independent and must match all six immutable artifact identities.
enum ReaderNeuralCandidateRegistry {
    private struct Pin:Equatable {let bytes:Int64;let sha:String;let source:String}
    private static let exact:[String:Pin]=[
        "model_int8.onnx":Pin(bytes:114202993,sha:"75635ea3b85a32d00094dcdd61a258aba87c160f7c264c304a7b3ae9d734195e",source:"https://huggingface.co/csukuangfj/kokoro-int8-multi-lang-v1_0/resolve/57adb37fc0e8d4bd430cfc1b8f8c2294945b9af2/model.int8.onnx"),
        "voices.bin":Pin(bytes:28200960,sha:"1c5a5b983d3d50d8586d437a51f3faa2da7919ce76a013c081e65671a3447c29",source:"https://huggingface.co/csukuangfj/kokoro-int8-multi-lang-v1_0/resolve/57adb37fc0e8d4bd430cfc1b8f8c2294945b9af2/voices.bin"),
        "tokens.txt":Pin(bytes:687,sha:"6ebb6bb288f20f3ae8d004d3c2ca27697da27c037d75e81a60e2a6a663f95425",source:"https://huggingface.co/csukuangfj/kokoro-int8-multi-lang-v1_0/resolve/57adb37fc0e8d4bd430cfc1b8f8c2294945b9af2/tokens.txt"),
        "g2p_encoder_int8.onnx":Pin(bytes:7442863,sha:"096c71ce8373bd6d4c364b9fb2b20d8bad069fe3377e8753bd0fe15547d4be7d",source:"https://huggingface.co/northlight-ai/gpl-free-multilingual-g2p-onnx/resolve/2df88f5dbfbafc2dc6f23ea126a779578096bcea/onnx/g2p_encoder_int8.onnx"),
        "g2p_decoder_int8.onnx":Pin(bytes:8760593,sha:"c49ed6acd4df71eb97cd9c85c91bdb9eb8b2dfbc603c3ce76773e8177b089b1f",source:"https://huggingface.co/northlight-ai/gpl-free-multilingual-g2p-onnx/resolve/2df88f5dbfbafc2dc6f23ea126a779578096bcea/onnx/g2p_decoder_int8.onnx"),
        "g2p_tokenizer.json":Pin(bytes:56791,sha:"c91cf2b63537edbcd03a45bb27dc5be86ca8f870b972870e791655d9d947f124",source:"https://huggingface.co/northlight-ai/gpl-free-multilingual-g2p-onnx/resolve/2df88f5dbfbafc2dc6f23ea126a779578096bcea/g2p_tokenizer.json")]
    private static func evidence(_ record:String)->String {
        SHA256.hash(data:Data(record.utf8)).map{String(format:"%02x",$0)}.joined()
    }
    // Internal evaluation only. Evidence records explicitly retain the
    // remaining limits; the default App Store configuration has no entries.
    private static var kokoroVariants: [ReaderNeuralSpanishAdapter.Variant] {
        #if TIFLO_KOKORO_INTERNATIONAL_DIAGNOSTIC
        return ReaderNeuralKokoroInventory.diagnosticVariants
        #else
        return ReaderNeuralSpanishAdapter.variants
        #endif
    }
    static func developmentApprovals()->[ReaderNeuralApprovedManifest.Approval] {
        let files=exact.map{name,pin in
            let license=name.hasPrefix("g2p_") ? "c453c7b25c9128700edbf46d323dcd6945cafdc2f74e24bf006171627dd5ebf7" :
                "cfc7749b96f63bd31c3c42b5c471bf756814053e847c10f3eb003417bc523d30"
            return ReaderNeuralApprovedManifest.DataFile(source:pin.source,artifact:.init(name:name,bytes:pin.bytes,sha256:pin.sha),license:"Apache-2.0",licenseEvidence:license)
        }
        let pkg=ReaderNeuralApprovedManifest.Package(files:files)
        let kokoroApprovals: [ReaderNeuralApprovedManifest.Approval] = kokoroVariants.map{variant in
            .init(voice:variant.voice,packages:[pkg],
                runtimeEvidence:evidence("International candidates not yet validated on iOS; Spanish-only prior evidence: Sherpa 2.0.4 and ORT 1.28.2: Android 48582750759 job149280706203 SUCCESS; iOS 48572033447 job149242361275 produced twelve valid clips, test deletion expectation corrected; latest iOS test pending. No production certification."),
                readingEvidence:evidence("Internal development only; four Spanish phrases and three voices, Android normalization/cancellation/recovery verified 48582750759; iOS combined 48558656242 SUCCESS. General reading fidelity and current iOS normalization verification remain pending. No production certification."),
                distributionEvidence:evidence("Internal development only; 48558751828 seven verified artifacts and four resumed transfers; 48563625907 exact runtime archive inventory; docs/reader-neural-kokoro-attributions.md. Public distribution not approved; full notices and dependency review required."),
                offline:true,noAdditionalCost:true)
        }
        return kokoroApprovals + kittenDevelopmentApprovals() + ReaderNeuralSupertonicRegistry.approvals()
    }
    private static func kittenDevelopmentApprovals() -> [ReaderNeuralApprovedManifest.Approval] {
        let base = "https://huggingface.co/KittenML/kitten-tts-2-pico/resolve/a5632deac7d92f6178db814d933eba746a97f2dc/"
        // KittenML, Kitten TTS 2 Pico. Apache-2.0 as declared in the pinned
        // model card (README.md), captured by diagnostic run 49308175641.
        let card = "ebb56326d2bfd9dd89b9cf7e11e966fc39b4714d5c3a716c7512cba29c788a56"
        func file(_ local: String, _ remote: String, _ bytes: Int64, _ digest: String)
            -> ReaderNeuralApprovedManifest.DataFile {
            .init(source: base + remote, artifact: .init(name: local, bytes: bytes, sha256: digest),
                  license: "Apache-2.0", licenseEvidence: card)
        }
        let model = ReaderNeuralApprovedManifest.Package(files: [
            file("model.onnx", "kitten_tts_2_pico_es_int4.onnx", 3967605, "53b72529e05b3bd92c754185cada01b9414947a6795a24540d792dcf2b7ad92c"),
            file("vocab.json", "vocab.json", 1313, "f96ba7baac25095152c28d9d23bca33685cd7411aad802f9fb1c9a3d2b06d046")
        ])
        let voices = ReaderNeuralApprovedManifest.Package(files: [
            file("voices.npz", "voices_es.npz", 2089950, "832e908c27bc7f8e63dbd96e2a9b15c8e45c7c67b9fe2aff27435887ea2e7c07")
        ])
        let assets = exact.filter { $0.key.hasPrefix("g2p_") }.map { name, pin in
            ReaderNeuralApprovedManifest.DataFile(source: pin.source,
                artifact: .init(name: name, bytes: pin.bytes, sha256: pin.sha), license: "Apache-2.0",
                licenseEvidence: "c453c7b25c9128700edbf46d323dcd6945cafdc2f74e24bf006171627dd5ebf7")
        }
        let frontend = ReaderNeuralApprovedManifest.Package(files: assets)
        return kittenVoiceHashes.keys.sorted().map { name in
            .init(voice: "kitten-pico-es:\(name):es", packages: [model, voices, frontend],
                runtimeEvidence: evidence("Diagnostic only: four voice matrices verified in run 49298033419; native ONNX build 49294327259. Real-device synthesis pending."),
                readingEvidence: evidence("Diagnostic only: offline Spanish corpus run 48133604866 used a different phonemizer; iOS frontend fidelity pending."),
                distributionEvidence: evidence("Unpublished development only: pinned KittenML model card run 49308175641 and upstream G2P notices. Distribution not cleared."),
                offline: true, noAdditionalCost: true)
        }
    }

    static func adapters()->[ReaderNeuralNativeRuntimeOwner.Adapter] {
        let manifest=ReaderNeuralApprovedManifest.production()
        let matches=manifest.packages.filter{id,pins in
            pins.count==exact.count && Set(pins.map{$0.artifact.name})==Set(exact.keys) &&
            pins.allSatisfy{p in p.version==id && exact[p.artifact.name]==Pin(bytes:p.artifact.bytes,sha:p.artifact.sha256,source:p.source)}
        }
        var adapters = kittenAdapters(manifest) + ReaderNeuralSupertonicRegistry.adapters(manifest)
        if matches.count == 1, let id = matches.keys.first {
            adapters += ReaderNeuralSpanishAdapter.adapters(approved: manifest.voices.mapValues { Set($0) },
                packageID: id, compatible: { true }, variants: kokoroVariants, open: ReaderNeuralKokoroEngine.open)
        }
        #if TIFLO_MOSS_DIAGNOSTIC
        adapters += ReaderNeuralMossAdapter.adapters(manifest)
        #endif
        #if TIFLO_MAGPIE_DIAGNOSTIC
        adapters += ReaderNeuralMagpieAdapter.adapters(manifest)
        #endif
        #if TIFLO_PHONON_LITERT_DIAGNOSTIC && canImport(MediaPipeTasksAudio)
        adapters += ReaderNeuralPhononLiteRTAdapter.adapters(manifest)
        #endif
        return adapters
    }
    private static let kittenVoiceHashes = [
        "elena": "cf8dd81492f8abee15d207743aaa23d2ee5d4c825ebeed03ac264bedf32fea95",
        "mateo": "fce203963fa919e87e22c390ce5832f9527fee1d9140c7b9464947b36e175780",
        "pablo": "4252607dda288d7ab8c23b5c072319a36bea43a264a2348dbb289cb969409dec",
        "sofia": "2af5752abe38204daf89718cfdc2de2c9a03a3e31511b79104e54f1b0be67ff4",
    ]

    private static func kittenVoice(_ name: String, in url: URL) throws -> Data {
        let failure = ReaderNeuralKittenInput.Failure.invalidVoice
        guard let expected = kittenVoiceHashes[name] else { throw failure }
        let archive = try Archive(url: url, accessMode: .read)
        let entries = archive.filter { $0.path == "\(name).npy" }
        let sampleBytes = 510 * 256 * MemoryLayout<Float>.stride
        guard entries.count == 1, let entry = entries.first, entry.type == .file,
              entry.uncompressedSize <= UInt64(sampleBytes + 4096) else { throw failure }
        var matrix = Data()
        _ = try archive.extract(entry) { chunk in
            guard chunk.count <= sampleBytes + 4096 - matrix.count else { throw failure }
            matrix.append(chunk)
        }
        let magic: [UInt8] = [0x93, 0x4e, 0x55, 0x4d, 0x50, 0x59, 1, 0]
        guard matrix.count >= 10, matrix.prefix(8).elementsEqual(magic) else { throw failure }
        let offset = 10 + Int(matrix[8]) + (Int(matrix[9]) << 8)
        guard offset <= matrix.count, matrix.count - offset == sampleBytes else { throw failure }
        let payload = Data(matrix.dropFirst(offset))
        // Pin the decoded little-endian C-order matrix to the independently
        // verified Python extraction of the same upstream archive.
        guard SHA256.hash(data: payload).map({ String(format: "%02x", $0) }).joined() == expected
        else { throw failure }
        return payload
    }

    private final class KittenHandle {
        var session: ReaderNeuralKittenSession?
        var frontend: ReaderNeuralLocalG2P?

        init(model: URL, archive: URL, name: String, frontendRoot: URL) throws {
            let vocabulary = try JSONDecoder().decode([String: Int64].self,
                from: Data(contentsOf: model.deletingLastPathComponent().appendingPathComponent("vocab.json")))
            let bytes = try ReaderNeuralCandidateRegistry.kittenVoice(name, in: archive)
            guard bytes.count == 510 * 256 * MemoryLayout<Float>.stride else {
                throw ReaderNeuralKittenInput.Failure.invalidVoice
            }
            var embedding = [Float](repeating: 0, count: 510 * 256)
            _ = embedding.withUnsafeMutableBytes { bytes.copyBytes(to: $0) }
            frontend = try ReaderNeuralLocalG2P(root: frontendRoot)
            session = try ReaderNeuralKittenSession(model: model, vocabulary: vocabulary, voiceEmbedding: embedding)
        }
    }

    private static func kittenAdapters(_ manifest: ReaderNeuralApprovedManifest.Compiled)
        -> [ReaderNeuralNativeRuntimeOwner.Adapter] {
        let frontendFiles: Set<String> = ["g2p_encoder_int8.onnx", "g2p_decoder_int8.onnx", "g2p_tokenizer.json"]
        return ["elena", "mateo", "pablo", "sofia"].compactMap { name in
            let voice = "kitten-pico-es:\(name):es"
            guard let ids = manifest.voices[voice], ids.count == 3 else { return nil }
            func package(with files: Set<String>) -> String? {
                ids.first { id in
                    manifest.packages[id].map { Set($0.map { $0.artifact.name }) == files } ?? false
                }
            }
            guard let modelID = package(with: ["model.onnx", "vocab.json"]),
                  let voiceID = package(with: ["voices.npz"]),
                  let frontendID = package(with: frontendFiles) else { return nil }
            let choice = ReaderNeuralReadingGate.Choice(voice: voice, packages: Set(ids))
            return .init(runtime: .init(choice: choice, uses: [.reading, .preview, .audio, .daisy], offline: true),
                         fragmentLimit: 120, open: { access in
                guard Set(access.directories.keys) == choice.packages,
                      let model = access.directories[modelID], let voice = access.directories[voiceID],
                      let frontend = access.directories[frontendID] else {
                    return .failedClean(ReaderNeuralSpanishAdapter.Failure.invalidLease)
                }
                do {
                    return .opened(try KittenHandle(model: model.appendingPathComponent("model.onnx"),
                        archive: voice.appendingPathComponent("voices.npz"), name: name, frontendRoot: frontend))
                } catch {
                    return .failedClean(error)
                }
            }, render: { raw, text, cancelled in
                guard let handle = raw as? KittenHandle, let session = handle.session,
                      let frontend = handle.frontend else {
                    throw ReaderNeuralSpanishAdapter.Failure.invalidHandle
                }
                let samples = try session.render(spanish: text, frontend: frontend, cancelled: cancelled)
                var pcm = ReaderLocalPCM(limit: 1_440_044)
                try pcm.append(samples, cancelled: cancelled)
                return try pcm.finish(cancelled: cancelled)
            }, close: { raw in
                guard let handle = raw as? KittenHandle else {
                    throw ReaderNeuralSpanishAdapter.Failure.invalidHandle
                }
                handle.session = nil
                handle.frontend = nil
            })
        }
    }
}
