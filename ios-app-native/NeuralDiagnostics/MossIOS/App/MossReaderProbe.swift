import Foundation
import AVFoundation
import CryptoKit

// Isolated iOS diagnostic. Uses the same 24 kHz WAV encoder as TifloLector.
final class MossReaderProbe {
    enum Failure: Error { case invalidAsset, invalidAudio }
    private struct Pins: Decodable {
        struct Item: Decodable { let repo: String; let name: String; let bytes: Int; let sha256: String }
        let files: [Item]
    }
    private let engine: MossIOSBridge
    convenience init(root: URL, pins: URL) throws {
        try self.init(ttsRoot: root.appendingPathComponent("MOSS-TTS-Nano-100M-ONNX", isDirectory: true),
                      codecRoot: root.appendingPathComponent("MOSS-Audio-Tokenizer-Nano-ONNX", isDirectory: true), pins: pins)
    }
    init(ttsRoot: URL, codecRoot: URL, pins: URL) throws {
        guard ttsRoot.isFileURL, codecRoot.isFileURL,
              ttsRoot.standardizedFileURL != codecRoot.standardizedFileURL else { throw Failure.invalidAsset }
        let expected = try JSONDecoder().decode(Pins.self, from: Data(contentsOf: pins)).files
        guard expected.count == 16 else { throw Failure.invalidAsset }
        for item in expected {
            guard let dir = item.repo.split(separator: "/").last,
                  ["MOSS-TTS-Nano-100M-ONNX", "MOSS-Audio-Tokenizer-Nano-ONNX"].contains(String(dir)),
                  !item.name.contains("/"), item.name != ".", item.name != ".." else { throw Failure.invalidAsset }
            let folder = dir == "MOSS-TTS-Nano-100M-ONNX" ? ttsRoot : codecRoot
            let folderInfo = try folder.resourceValues(forKeys: [.isDirectoryKey,.isSymbolicLinkKey])
            guard folderInfo.isDirectory == true, folderInfo.isSymbolicLink == false else { throw Failure.invalidAsset }
            let file = folder.appendingPathComponent(item.name)
            let info = try file.resourceValues(forKeys: [.isRegularFileKey,.isSymbolicLinkKey,.fileSizeKey])
            guard info.isRegularFile == true, info.isSymbolicLink == false, info.fileSize == item.bytes else { throw Failure.invalidAsset }
            let handle = try FileHandle(forReadingFrom: file)
            defer { try? handle.close() }
            var hash = SHA256(), size = 0
            while let data = try handle.read(upToCount: 1_048_576), !data.isEmpty {
                size += data.count
                guard size <= item.bytes else { throw Failure.invalidAsset }
                hash.update(data: data)
            }
            guard size == item.bytes, hash.finalize().map({String(format:"%02x",$0)}).joined() == item.sha256
            else { throw Failure.invalidAsset }
        }
        engine = try MossIOSBridge(ttsRoot: ttsRoot, codecRoot: codecRoot)
    }
    func wav(_ text: String, cancelled: () -> Bool) throws -> Data {
        guard !cancelled() else { throw CancellationError() }
        let bytes = try withoutActuallyEscaping(cancelled) { check in
            try engine.render(text: text, cancelled: check)
        }
        guard !bytes.isEmpty, bytes.count % MemoryLayout<Float>.size == 0 else { throw Failure.invalidAudio }
        var samples = [Float](repeating: 0, count: bytes.count / MemoryLayout<Float>.size)
        _ = samples.withUnsafeMutableBytes { bytes.copyBytes(to: $0) }
        let rate = Int(engine.sampleRate)
        guard (8_000...96_000).contains(rate), samples.count <= rate * 30, samples.allSatisfy(\.isFinite) else { throw Failure.invalidAudio }
        if rate != 24_000 {
            guard let src = AVAudioFormat(standardFormatWithSampleRate: Double(rate), channels: 1),
                  let dst = AVAudioFormat(standardFormatWithSampleRate: 24_000, channels: 1),
                  let converter = AVAudioConverter(from: src, to: dst),
                  let input = AVAudioPCMBuffer(pcmFormat: src, frameCapacity: AVAudioFrameCount(samples.count)),
                  let channel = input.floatChannelData?[0],
                  let output = AVAudioPCMBuffer(pcmFormat: dst, frameCapacity: 720_032) else { throw Failure.invalidAudio }
            input.frameLength = AVAudioFrameCount(samples.count)
            samples.withUnsafeBufferPointer { if let base = $0.baseAddress { channel.update(from: base, count: $0.count) } }
            var provided = false
            var error: NSError?
            let status = converter.convert(to: output, error: &error) { _, flag in
                if provided { flag.pointee = .endOfStream; return nil }
                provided = true; flag.pointee = .haveData; return input
            }
            guard status != .error, error == nil, (1...720_000).contains(Int(output.frameLength)),
                  let pcm = output.floatChannelData?[0] else { throw Failure.invalidAudio }
            samples = Array(UnsafeBufferPointer(start: pcm, count: Int(output.frameLength)))
        }
        guard !cancelled(), samples.allSatisfy(\.isFinite) else { throw Failure.invalidAudio }
        let peak = samples.map { abs($0) }.max() ?? 0
        guard peak > 0.0001 else { throw Failure.invalidAudio }
        if peak > 0.95 { samples = samples.map { $0 * (0.95 / peak) } }
        var wav = ReaderLocalPCM(limit: 1_440_044)
        try wav.append(samples, cancelled: cancelled)
        return try wav.finish(cancelled: cancelled)
    }
}
