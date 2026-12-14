import Foundation

/// Voice-style tensors supplied with the pinned Supertonic 3 model.
enum ReaderNeuralSupertonicStyle {
    enum Failure: Error { case invalidShape, invalidValue }

    struct Tensor {
        let shape: [Int64]
        let values: [Float]
    }

    private struct File: Decodable {
        let style_ttl: Style
        let style_dp: Style
    }

    private struct Style: Decodable {
        let dims: [Int]
        let data: [[[Float]]]

        func tensor(rows: Int, columns: Int) throws -> Tensor {
            guard dims == [1, rows, columns], data.count == 1,
                  let matrix = data.first, matrix.count == rows,
                  matrix.allSatisfy({ $0.count == columns }) else {
                throw Failure.invalidShape
            }
            let values = matrix.flatMap { $0 }
            guard values.allSatisfy(\.isFinite) else { throw Failure.invalidValue }
            return Tensor(shape: dims.map { Int64($0) }, values: values)
        }
    }

    static func decode(_ data: Data) throws -> (textToLatent: Tensor, duration: Tensor) {
        let file = try JSONDecoder().decode(File.self, from: data)
        return (try file.style_ttl.tensor(rows: 50, columns: 256),
                try file.style_dp.tensor(rows: 8, columns: 16))
    }
}
