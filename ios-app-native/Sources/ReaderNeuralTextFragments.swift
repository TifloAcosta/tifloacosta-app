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
    static func next(_ text: String, from offset: Int, limit: Int) -> Fragment? {
        guard offset >= 0, limit >= 2, offset < text.utf16.count,
              let start16 = text.utf16.index(text.utf16.startIndex, offsetBy: offset, limitedBy: text.utf16.endIndex),
              let start = String.Index(start16, within: text.unicodeScalars) else { return nil }
        let scalars = text.unicodeScalars
        var cursor = start
        var units = 0
        var preferred: (index: String.Index, units: Int)?
        while cursor < scalars.endIndex {
            let scalar = scalars[cursor]
            let width = scalar.value > 0xffff ? 2 : 1
            guard width <= limit - units else { break }
            units += width
            cursor = scalars.index(after: cursor)
            if units >= limit / 2 && breaks.contains(scalar.value) { preferred = (cursor, units) }
        }
        guard units > 0 else { return nil }
        if cursor < scalars.endIndex, let preferred { cursor = preferred.index; units = preferred.units }
        // An unusually long word may require a scalar boundary; never split
        // a surrogate pair, normalize, trim or silently discard source text.
        return Fragment(start: offset, end: offset + units,
                        text: String(scalars[start..<cursor]))
    }
}
