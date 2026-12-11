import Foundation
import CryptoKit

enum NativeCinemaDecompression {
    static func decode(_ input: Data, gzip: Bool, version: Bool = false) throws -> Data {
        let limit = version ? 1024 * 1024 : 128 * 1024 * 1024
        var output = Data(count: limit)
        var size = limit
        let result = input.withUnsafeBytes { src in
            output.withUnsafeMutableBytes { dst in
                let a = src.bindMemory(to: UInt8.self).baseAddress
                let b = dst.bindMemory(to: UInt8.self).baseAddress
                return gzip ? tiflo_cinema_gzip(a, input.count, b, &size)
                            : tiflo_cinema_bz2(a, input.count, b, &size)
            }
        }
        guard result == 0, size > 0, size <= limit else {
            if result == 1 { throw NativeAudiocinematecaCatalogueError.tooLarge }
            throw NativeAudiocinematecaCatalogueError.invalidCatalogue
        }
        output.count = size
        return output
    }
}

/// Cache only after successful authenticated version check and complete parse.
/// No credentials, media or catalogue are sent to a TifloAcosta server.
actor NativeAudiocinematecaCache {
    static let shared = NativeAudiocinematecaCache()
    struct SearchCatalogue: Sendable {
        let entries: [NativeAudiocinematecaCatalogueIndex.Entry]
        let stale: Bool
    }
    private var activeRequests = 0
    private var searchSnapshot: (stamp: String, version: String, date: Date, entries: [NativeAudiocinematecaCatalogueIndex.Entry])?
    private struct Snapshot: Codable {
        let accountID: String
        let version: String
        let compressed: Data
    }
    private static func location() throws -> URL {
        let base = try FileManager.default.url(for: .cachesDirectory, in: .userDomainMask,
                                               appropriateFor: nil, create: true)
        return base.appendingPathComponent("audiocinemateca-catalogue-v1.plist")
    }
    static func clear() throws {
        let url = try location()
        if FileManager.default.fileExists(atPath: url.path) {
            try FileManager.default.removeItem(at: url)
        }
    }
    /// User-requested cleanup is actor-isolated. Active authenticated searches
    /// and refreshes may suspend, so defer deletion until all of them finish.
    func manageCache(clear: Bool) -> NativeCinemaDriveIndex.CacheCleanupResult {
        guard activeRequests == 0 else {
            return .init(remaining: 0, removed: 0, skipped: true, failed: false)
        }
        let manager = FileManager.default
        if clear { searchSnapshot = nil }
        guard let url = try? Self.location() else {
            return .init(remaining: 0, removed: 0, skipped: false, failed: true)
        }
        do {
            let attributes = try manager.attributesOfItem(atPath: url.path)
            guard attributes[.type] as? FileAttributeType == .typeRegular,
                  let size = (attributes[.size] as? NSNumber)?.int64Value else {
                return .init(remaining: 0, removed: 0, skipped: false, failed: true)
            }
            guard clear else { return .init(remaining: size, removed: 0, skipped: false, failed: false) }
            do {
                try manager.removeItem(at: url)
                return .init(remaining: 0, removed: size, skipped: false, failed: false)
            } catch {
                return .init(remaining: size, removed: 0, skipped: false, failed: true)
            }
        } catch {
            let ns = error as NSError
            let missing = ns.domain == NSCocoaErrorDomain &&
                [NSFileNoSuchFileError, NSFileReadNoSuchFileError].contains(ns.code)
            return .init(remaining: 0, removed: 0, skipped: false, failed: !missing)
        }
    }

    private func digest(_ data: Data) -> String {
        SHA256.hash(data: data).map { String(format: "%02x", $0) }.joined()
    }
    func cachedEntries(account: NativeAudiocinematecaCredentials.Account) throws -> [NativeAudiocinematecaCatalogueIndex.Entry] {
        let url = try Self.location()
        guard let attributes = try? FileManager.default.attributesOfItem(atPath: url.path),
              let length = attributes[.size] as? NSNumber, length.int64Value <= 40 * 1024 * 1024,
              let data = try? Data(contentsOf: url),
              let snapshot = try? PropertyListDecoder().decode(Snapshot.self, from: data),
              snapshot.accountID == digest(Data(account.username.utf8)),
              let current = NativeAudiocinematecaCredentials.load(),
              current.username == account.username, current.password == account.password else { return [] }
        return try NativeAudiocinematecaCatalogueIndex.parse(NativeCinemaDecompression.decode(snapshot.compressed, gzip: snapshot.compressed.starts(with: [31,139])))
    }

    private func accountStamp(_ account: NativeAudiocinematecaCredentials.Account) -> String {
        digest(Data((account.username + "\u{0}" + account.password).utf8))
    }
    private func remember(_ entries: [NativeAudiocinematecaCatalogueIndex.Entry],
                          account: NativeAudiocinematecaCredentials.Account, version: String) {
        searchSnapshot = (accountStamp(account), version, Date(), entries)
    }
    func searchEntries(account: NativeAudiocinematecaCredentials.Account) async throws -> SearchCatalogue {
        activeRequests += 1
        defer { activeRequests -= 1 }
        guard let current = NativeAudiocinematecaCredentials.load(),
              current.username == account.username, current.password == account.password else {
            searchSnapshot = nil
            throw NativeAudiocinematecaCatalogueError.invalidAccount
        }
        if let snapshot = searchSnapshot, snapshot.stamp == accountStamp(account),
           Date().timeIntervalSince(snapshot.date) >= 0,
           Date().timeIntervalSince(snapshot.date) < 300 {
            return SearchCatalogue(entries: snapshot.entries, stale: false)
        }
        do {
            let entries = try await refresh(account: account)
            return SearchCatalogue(entries: entries, stale: false)
        } catch NativeAudiocinematecaCatalogueError.denied {
            searchSnapshot = nil
            throw NativeAudiocinematecaCatalogueError.denied
        } catch NativeAudiocinematecaCatalogueError.invalidAccount {
            searchSnapshot = nil
            throw NativeAudiocinematecaCatalogueError.invalidAccount
        } catch {
            try Task.checkCancellation()
            // A temporary update error must not discard a previously authenticated
            // complete catalogue. A rejected or changed account never uses this path.
            if let entries = try? cachedEntries(account: account), !entries.isEmpty {
                return SearchCatalogue(entries: entries, stale: true)
            }
            throw error
        }
    }

    func refresh(account: NativeAudiocinematecaCredentials.Account) async throws -> [NativeAudiocinematecaCatalogueIndex.Entry] {
        activeRequests += 1
        defer { activeRequests -= 1 }
        do {
            return try await refreshAuthenticated(account: account)
        } catch NativeAudiocinematecaCatalogueError.denied {
            if let current = NativeAudiocinematecaCredentials.load(),
               current.username == account.username, current.password == account.password {
                searchSnapshot = nil
                try? Self.clear()
            }
            throw NativeAudiocinematecaCatalogueError.denied
        }
    }

    private func refreshAuthenticated(account: NativeAudiocinematecaCredentials.Account) async throws -> [NativeAudiocinematecaCatalogueIndex.Entry] {
        let accountID = digest(Data(account.username.utf8))
        let rawVersion = try await NativeAudiocinematecaCatalogueClient.fetch(.version, account: account)
        let versionData = try NativeCinemaDecompression.decode(rawVersion, gzip: true, version: true)
        _ = try JSONSerialization.jsonObject(with: versionData)
        guard let current = NativeAudiocinematecaCredentials.load(),
              current.username == account.username, current.password == account.password else {
            throw NativeAudiocinematecaCatalogueError.invalidAccount
        }
        let version = digest(versionData)
        // A successful authenticated version check makes the already parsed
        // in-memory catalogue current without decompression or JSON parsing.
        try Task.checkCancellation()
        if let snapshot = searchSnapshot, snapshot.stamp == accountStamp(account),
           snapshot.version == version {
            remember(snapshot.entries, account: account, version: version)
            return snapshot.entries
        }
        let url = try Self.location()
        if let attributes = try? FileManager.default.attributesOfItem(atPath: url.path),
           let length = attributes[.size] as? NSNumber, length.int64Value <= 40 * 1024 * 1024,
           let data = try? Data(contentsOf: url),
           let cache = try? PropertyListDecoder().decode(Snapshot.self, from: data),
           cache.accountID == accountID, cache.version == version,
           let decoded = try? NativeCinemaDecompression.decode(cache.compressed, gzip: cache.compressed.starts(with: [31,139])),
           let entries = try? NativeAudiocinematecaCatalogueIndex.parse(decoded), !entries.isEmpty {
            remember(entries, account: account, version: version)
            return entries
        }
        let compressed: Data
        do {
            compressed = try await NativeAudiocinematecaCatalogueClient.fetch(.catalogue, account: account)
        } catch NativeAudiocinematecaCatalogueError.invalidResponse {
            compressed = try await NativeAudiocinematecaCatalogueClient.fetch(.catalogueGzip, account: account)
        }
        let decoded = try NativeCinemaDecompression.decode(compressed, gzip: compressed.starts(with: [31,139]))
        let entries = try NativeAudiocinematecaCatalogueIndex.parse(decoded)
        guard !entries.isEmpty else { throw NativeAudiocinematecaCatalogueError.invalidCatalogue }
        // Check current account after suspension before publishing a cache.
        guard let latest = NativeAudiocinematecaCredentials.load(),
              latest.username == account.username, latest.password == account.password else {
            throw NativeAudiocinematecaCatalogueError.invalidAccount
        }
        let encoder = PropertyListEncoder()
        encoder.outputFormat = .binary
        let data = try encoder.encode(Snapshot(accountID: accountID, version: version, compressed: compressed))
        // Cache storage is an optimization, not a condition for valid authenticated results.
        try? data.write(to: url, options: [.atomic, .completeFileProtection])
        remember(entries, account: account, version: version)
        return entries
    }
}
