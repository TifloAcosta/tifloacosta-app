import Foundation
import CryptoKit
import ZIPFoundation

// Shared exact production-candidate NPZ importer. No fixture substitution.
enum ReaderNeuralKittenArchive {
    static let hashes = [
        "elena": "cf8dd81492f8abee15d207743aaa23d2ee5d4c825ebeed03ac264bedf32fea95",
        "mateo": "fce203963fa919e87e22c390ce5832f9527fee1d9140c7b9464947b36e175780",
        "pablo": "4252607dda288d7ab8c23b5c072319a36bea43a264a2348dbb289cb969409dec",
        "sofia": "2af5752abe38204daf89718cfdc2de2c9a03a3e31511b79104e54f1b0be67ff4",
    ]

    static func matrix(_ name: String, in url: URL) throws -> Data {
        let failure = ReaderNeuralKittenInput.Failure.invalidVoice
        guard let expected = hashes[name] else { throw failure }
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

}
