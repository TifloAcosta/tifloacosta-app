import Foundation

// UTF-16 offsets are explicit adapter coordinates, not a change to the
// existing persisted position format. Split lazily and retain all source text.
enum ReaderNeuralTextFragments {
    struct Fragment: Equatable {
        let start: Int
        let end: Int
        let text: String
    }
    // Preferred sentence/word boundaries, shared with the Android adapter.
    private static let breaks: Set<UInt32> = [9,10,13,32,33,44,46,58,59,63,160,0x2028,0x2029,0x202f,0x3000,0x3002,0xff01,0xff1f]
    // Keep a scalar index across consecutive fragments. Seeking is the only
    // operation that translates an absolute UTF-16 offset from the beginning.
    struct Cursor {
        private let text: String
        private var index: String.Index
        private(set) var position: Int
        init?(_ text: String, from offset: Int = 0) {
            guard offset >= 0,
                  let start16 = text.utf16.index(text.utf16.startIndex, offsetBy: offset, limitedBy: text.utf16.endIndex),
                  let start = String.Index(start16, within: text.unicodeScalars) else { return nil }
            self.text = text; index = start; position = offset
        }
        mutating func next(limit: Int) -> Fragment? {
            let scalars = text.unicodeScalars
            guard limit >= 2, index < scalars.endIndex else { return nil }
            var end = index
            var units = 0
            var preferred: (index: String.Index, units: Int)?
            while end < scalars.endIndex {
                let scalar = scalars[end]
                let width = scalar.value > 0xffff ? 2 : 1
                guard width <= limit - units else { break }
                units += width
                end = scalars.index(after: end)
                if units >= limit / 2 && breaks.contains(scalar.value) { preferred = (end, units) }
            }
            guard units > 0 else { return nil }
            if end < scalars.endIndex, let preferred { end = preferred.index; units = preferred.units }
            let fragment = Fragment(start: position, end: position + units,
                                    text: String(scalars[index..<end]))
            index = end; position += units
            return fragment
        }
    }
    // Magpie receives prose without hard line-wrapping whitespace. This is
    // synthesis-only text; cursor offsets and persisted text stay untouched.
    static func magpieSpokenText(_ text: String) -> String {
        text.split(whereSeparator: \.isWhitespace).joined(separator: " ")
    }
    // The limit is supplied by the approved runtime, not by document size.
    static func exportParts(_ text: String, limit: Int) -> [String]? {
        guard (2...1200).contains(limit), var cursor = Cursor(text) else { return nil }
        var parts: [String] = []
        while let fragment = cursor.next(limit: limit) { parts.append(fragment.text) }
        guard cursor.position == text.utf16.count else { return nil }
        return parts
    }
    static func next(_ text: String, from offset: Int, limit: Int) -> Fragment? {
        guard var cursor = Cursor(text, from: offset) else { return nil }
        return cursor.next(limit: limit)
    }
}
