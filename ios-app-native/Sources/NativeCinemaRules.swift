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
        titleKeyFromFolded(searchKey(text))
    }

    private static func titleKeyFromFolded(_ folded: String) -> String {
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

    struct PreparedQuery {
        private let key: String
        private let normalized: String

        init(_ text: String) {
            key = NativeCinemaRules.searchKey(text)
            normalized = NativeCinemaRules.titleKeyFromFolded(key)
        }

        func matches(_ fields: [String]) -> Bool {
            if key.isEmpty { return true }
            return fields.contains { field in
                let folded = NativeCinemaRules.searchKey(field)
                return folded.contains(key) || (!normalized.isEmpty && NativeCinemaRules.titleKeyFromFolded(folded).contains(normalized))
            }
        }

        fileprivate func rank(_ fields: [String]) -> Int {
            var best = 2
            for field in fields {
                let folded = NativeCinemaRules.searchKey(field)
                if folded == key { return 0 }
                let title = NativeCinemaRules.titleKeyFromFolded(folded)
                if !normalized.isEmpty && title == normalized { return 0 }
                if folded.hasPrefix(key) || (!normalized.isEmpty && title.hasPrefix(normalized)) { best = 1 }
            }
            return best
        }
    }

    static func matchesKey(_ key: String, fields: [String]) -> Bool {
        PreparedQuery(key).matches(fields)
    }

    static func ranked<T>(_ values: [T], query: String, titles: (T) -> [String]) -> [T] {
        let prepared = PreparedQuery(query)
        guard !searchKey(query).isEmpty else { return values }
        // Only three relevance levels: stable linear partition, no comparison sort.
        var buckets: [[T]] = [[], [], []]
        for value in values { buckets[prepared.rank(titles(value))].append(value) }
        return buckets.flatMap { $0 }
    }

    // Only repeated stable identities are duplicates, not identical titles.
    static func uniqueResults<T, ID: Hashable>(_ values: [T], id: (T) -> ID) -> [T] {
        var seen = Set<ID>()
        return values.filter { seen.insert(id($0)).inserted }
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

    static func canDeclareEmpty(completed: Bool, count: Int, unavailable: Int, partial: Int, attempted: Int, stale: Int = 0) -> Bool {
        completed && count == 0 && unavailable == 0 && partial == 0 && attempted > 0 && stale == 0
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
