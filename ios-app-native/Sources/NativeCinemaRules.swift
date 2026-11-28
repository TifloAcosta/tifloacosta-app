import Foundation

enum NativeCinemaRules {
    static func searchKey(_ text: String) -> String {
        text.trimmingCharacters(in: .whitespacesAndNewlines)
            .folding(options: [.caseInsensitive, .diacriticInsensitive, .widthInsensitive],
                     locale: Locale(identifier: "en_US_POSIX"))
            .replacingOccurrences(of: "ß", with: "ss")
            .replacingOccurrences(of: "œ", with: "oe")
            .replacingOccurrences(of: "æ", with: "ae")
            .replacingOccurrences(of: "ø", with: "o")
            .replacingOccurrences(of: "ł", with: "l")
    }

    static func matches(_ query: String, fields: [String]) -> Bool {
        matchesKey(searchKey(query), fields: fields)
    }

    // Search equivalence is deliberately broader than version identity.
    // Normalize word separators and typographic apostrophes, but keep the
    // original title and the strict version grouping key unchanged.
    static func titleSearchKey(_ text: String) -> String {
        let folded = searchKey(text)
        var words = ""
        for scalar in folded.unicodeScalars {
            if CharacterSet.alphanumerics.contains(scalar) || CharacterSet.nonBaseCharacters.contains(scalar) {
                words.unicodeScalars.append(scalar)
            } else if scalar == "'" || scalar == "’" || scalar == "ʼ" {
                continue
            } else {
                if !words.isEmpty && !words.hasSuffix(" ") { words.append(" ") }
            }
        }
        return words.trimmingCharacters(in: .whitespaces)
    }

    static func matchesKey(_ key: String, fields: [String]) -> Bool {
        if key.isEmpty { return true }
        let normalized = titleSearchKey(key)
        return fields.contains {
            searchKey($0).contains(key) || (!normalized.isEmpty && titleSearchKey($0).contains(normalized))
        }
    }

    static func ranked<T>(_ values: [T], query: String, titles: (T) -> [String]) -> [T] {
        let key = searchKey(query)
        guard !key.isEmpty else { return values }
        let rankedValues = values.enumerated().map { index, value in
            let keys = titles(value).map(searchKey)
            let normalized = titleSearchKey(key)
            let titleKeys = keys.map(titleSearchKey)
            let exact = keys.contains(key) || (!normalized.isEmpty && titleKeys.contains(normalized))
            let prefix = keys.contains { $0.hasPrefix(key) } || (!normalized.isEmpty && titleKeys.contains { $0.hasPrefix(normalized) })
            let rank = exact ? 0 : prefix ? 1 : 2
            return (index: index, value: value, rank: rank)
        }
        return rankedValues.sorted {
            $0.rank == $1.rank ? $0.index < $1.index : $0.rank < $1.rank
        }.map { $0.value }
    }

    // Prefer audio only among matching versions in the same catalogue and folder.
    // Leave every version available; never infer equivalence across languages,
    // providers, unrelated titles or differently named episodes.
    static func preferAudioVersions<T>(_ values: [T], group: (T) -> [String]?, isVideo: (T) -> Bool) -> [T] {
        var groups: [[String]: [Int]] = [:]
        for (index, value) in values.enumerated() {
            if let key = group(value), !key.isEmpty {
                groups[key, default: []].append(index)
            }
        }
        var result = values
        for indices in groups.values where indices.count > 1 {
            let ordered = indices.filter { !isVideo(values[$0]) } + indices.filter { isVideo(values[$0]) }
            for (position, original) in zip(indices, ordered) {
                result[position] = values[original]
            }
        }
        return result
    }

    static func permits<T: Equatable>(_ selected: T, all: T, actual: T) -> Bool {
        selected == all || selected == actual
    }
    static func seekTarget(position: Double, delta: Double, duration: Double) -> Double? {
        guard position.isFinite, delta.isFinite else { return nil }
        let candidate = position + delta
        guard candidate.isFinite else { return nil }
        return max(0, duration.isFinite && duration > 0 ? min(duration, candidate) : candidate)
    }
    static func orderedParts<T>(_ values: [(Int, Int, T)]) -> [T]? {
        guard let total = values.first?.1, (1...100).contains(total),
              values.allSatisfy({ $0.1 == total }), values.count == total,
              Set(values.map { $0.0 }) == Set(1...total) else { return nil }
        return values.sorted { $0.0 < $1.0 }.map { $0.2 }
    }
    static func upsert<T: Identifiable>(_ value: T, in entries: [T], limit: Int = 100) -> [T] {
        Array(([value] + entries.filter { $0.id != value.id }).prefix(max(0, limit)))
    }
    static func preferredPartIndex(keys: [String], recent: [(String, Bool)], fromBeginning: Bool) -> Int {
        guard !fromBeginning else { return 0 }
        if let latest = recent.first(where: { !$0.1 && keys.contains($0.0) }),
           let index = keys.firstIndex(of: latest.0) { return index }
        if keys.count > 1, let latest = recent.first(where: { $0.1 && keys.contains($0.0) }),
           let index = keys.firstIndex(of: latest.0), index + 1 < keys.count { return index + 1 }
        return 0
    }

    static func canDeclareEmpty(completed: Bool, count: Int, unavailable: Int, partial: Int, attempted: Int) -> Bool {
        completed && count == 0 && unavailable == 0 && partial == 0 && attempted > 0
    }
}

// Measures completed automatic catalogue attempts, not elapsed time or remote pages.
struct NativeCinemaSearchProgress {
    private let planned: Set<String>
    private var finished: Set<String> = []
    init(planned: [String] = []) { self.planned = Set(planned) }
    var total: Int { planned.count }
    var completed: Int { finished.count }
    var percent: Int { total > 0 ? completed * 100 / total : 0 }
    // Announce real milestones only, never 100% before the final result announcement.
    mutating func finish(_ id: String) -> Bool {
        let previous = percent / 25
        guard planned.contains(id), finished.insert(id).inserted else { return false }
        return completed < total && percent / 25 > previous
    }
}
