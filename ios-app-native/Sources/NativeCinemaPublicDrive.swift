import Foundation
import CryptoKit
import OSLog

/// Read-only access to publisher-authorized public Google Drive catalogues.
/// Uses a separately restricted Google Drive API key. It never requests a
/// user's Google account or another feature's OAuth token. Local metadata
/// indexes are time-limited and every selected work is checked live.
struct NativeCinemaPublicDriveEntry: Identifiable, Equatable, Codable, Sendable {
    let id: String
    let name: String
    let isFolder: Bool
    let size: Int64?
    let resourceKey: String?

    var isSupportedMedia: Bool {
        let ext = (name as NSString).pathExtension.lowercased()
        return ["mp3", "m4a", "m4b", "aac", "wav", "aif", "aiff",
                "caf", "flac", "mp4", "m4v", "mov"].contains(ext)
    }

    var isVideo: Bool {
        ["mp4", "m4v", "mov"].contains((name as NSString).pathExtension.lowercased())
    }
}

struct NativeCinemaPublicDrivePage: Sendable {
    let entries: [NativeCinemaPublicDriveEntry]
    let nextCursor: String?
    var incomplete = false
}

enum NativeCinemaPublicDriveError: LocalizedError, Equatable {
    case unconfigured, invalidFolder, badResponse, denied, noLongerAvailable,
         unavailable, temporarilyLimited, oversized, unsupported

    var errorDescription: String? {
        switch self {
        case .unconfigured:
            return MusicLocalized.message("El catálogo público de Google Drive necesita terminar su configuración.")
        case .invalidFolder:
            return MusicLocalized.message("El enlace a la carpeta no es válido.")
        case .badResponse:
            return MusicLocalized.message("Google Drive ha devuelto un catálogo que no se puede leer.")
        case .denied:
            return MusicLocalized.message("Google Drive no permite consultar esta obra con los permisos publicados.")
        case .noLongerAvailable:
            return MusicLocalized.message("Esta obra ya no está disponible en el catálogo.")
        case .unavailable:
            return MusicLocalized.message("No se ha podido contactar con Google Drive.")
        case .temporarilyLimited:
            // Use the selected app language, not the device locale.
            switch NativeAppLanguage.code(for: UserDefaults.standard.integer(forKey: NativeAppLanguage.storageKey)) {
            case "en": return "Google Drive has temporarily limited access. Try again later."
            case "pt": return "O Google Drive limitou temporariamente o acesso. Tente novamente mais tarde."
            case "fr": return "Google Drive a temporairement limité l’accès. Réessayez plus tard."
            case "it": return "Google Drive ha temporaneamente limitato l’accesso. Riprova più tardi."
            case "de": return "Google Drive hat den Zugriff vorübergehend eingeschränkt. Versuche es später erneut."
            default: return "Google Drive ha limitado temporalmente el acceso. Inténtalo más tarde."
            }
        case .oversized:
            return MusicLocalized.message("El archivo supera el tamaño máximo permitido de 2 GB.")
        case .unsupported:
            return MusicLocalized.message("Este formato no se puede reproducir desde Google Drive.")
        }
    }
}

// Shared by catalogue and progressive media. Never display or log the raw
// response, URLs, resource keys or credential-bearing diagnostic metadata.
enum NativeCinemaDriveHTTP {
    static func failure(status: Int, body: Data = Data()) -> NativeCinemaPublicDriveError? {
        if (200..<300).contains(status) { return nil }
        if status == 404 || status == 410 { return .noLongerAvailable }
        if status == 429 { return .temporarilyLimited }
        if status == 401 { return .unconfigured }
        var reasons = Set<String>()
        if body.count <= 64 * 1024,
           let document = (try? JSONSerialization.jsonObject(with: body)) as? [String: Any],
           let error = document["error"] as? [String: Any] {
            for item in (error["errors"] as? [[String: Any]] ?? []) + (error["details"] as? [[String: Any]] ?? []) {
                if let reason = item["reason"] as? String { reasons.insert(reason.lowercased()) }
            }
        }
        let limits: Set<String> = ["ratelimitexceeded", "userratelimitexceeded", "dailylimitexceeded",
            "downloadquotaexceeded", "quotaexceeded", "sharingratelimitexceeded", "rate_limit_exceeded",
            "resource_exhausted", "quota_exceeded"]
        let configuration: Set<String> = ["keyinvalid", "accessnotconfigured", "iprefererblocked",
            "billingnotactive", "api_key_invalid", "api_key_service_blocked", "api_key_ios_app_blocked",
            "api_key_http_referrer_blocked", "api_key_ip_address_blocked", "service_disabled"]
        let permission: Set<String> = ["insufficientfilepermissions", "appnotauthorizedtofile",
            "cannotdownloadfile", "filenotdownloadable", "downloadrestrictedforrevision"]
        if !reasons.isDisjoint(with: limits) { return .temporarilyLimited }
        if !reasons.isDisjoint(with: configuration) { return .unconfigured }
        if status == 403 && !reasons.isDisjoint(with: permission) { return .denied }
        // Unclassified 403 is not evidence that the publisher removed access.
        return .unavailable
    }
}

final class NativeCinemaPublicDriveRedirects: NSObject, URLSessionTaskDelegate {
    func urlSession(_ session: URLSession, task: URLSessionTask,
                    willPerformHTTPRedirection response: HTTPURLResponse,
                    newRequest request: URLRequest,
                    completionHandler: @escaping (URLRequest?) -> Void) {
        // Do not send API keys to any Google Drive download redirection host.
        completionHandler(nil)
    }
}

final class NativeCinemaPublicDrive {
    /// The client key is public on iOS; restrict it in Google Cloud to the
    /// Google Drive API and this bundle ID. Never use an OAuth client secret.
    static var configuredKey: String? {
        guard let key = Bundle.main.object(
            forInfoDictionaryKey: "TifloCinemaPublicDriveAPIKey") as? String,
              key.hasPrefix("AIza"), (30...200).contains(key.count),
              key.unicodeScalars.allSatisfy({
                  CharacterSet(charactersIn:
                    "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789_-").contains($0)
              }) else { return nil }
        return key
    }

    /// These IDs are links the publisher explicitly offered for public access,
    /// not bearer credentials. Keep the resource keys separate if supplied.
    static func publisherRoot(for sourceID: String) -> NativeCinemaPublicDriveEntry? {
        let setting: String
        switch sourceID {
        case "audesc-es": setting = "TifloCinemaAudescSpainFolderID"
        case "audesc-latino": setting = "TifloCinemaAudescLatinoFolderID"
        default: return nil
        }
        guard let id = Bundle.main.object(forInfoDictionaryKey: setting) as? String,
              isValidID(id) else { return nil }
        let keyName = setting.replacingOccurrences(of: "FolderID", with: "ResourceKey")
        let resourceKey = Bundle.main.object(forInfoDictionaryKey: keyName) as? String
        return NativeCinemaPublicDriveEntry(
            id: id, name: sourceID == "audesc-es" ? "Audesc España" : "Audesc Latino",
            isFolder: true, size: nil,
            resourceKey: resourceKey.flatMap { isValidID($0) ? $0 : nil }
        )
    }

    /// A safe original-provider fallback independent of any API key.
    /// The official Drive interface remains accessible when the native
    /// catalogue connector is not yet enabled or a request is refused.
    static func originalFolderURL(for sourceID: String) -> URL? {
        guard let folder = publisherRoot(for: sourceID) else { return nil }
        var url = URLComponents()
        url.scheme = "https"
        url.host = "drive.google.com"
        url.path = "/drive/folders/" + folder.id
        if let resourceKey = folder.resourceKey {
            url.queryItems = [URLQueryItem(name: "resourcekey", value: resourceKey)]
        }
        return url.url
    }

    private let key: String
    private let session: URLSession
    private static let sizeLimit: Int64 = 2_000_000_000
    private static let metadataLimit = 2_000_000

    init() throws {
        guard let key = Self.configuredKey else {
            throw NativeCinemaPublicDriveError.unconfigured
        }
        self.key = key
        self.session = URLSession(
            configuration: URLSessionConfiguration.ephemeral,
            delegate: NativeCinemaPublicDriveRedirects(),
            delegateQueue: nil
        )
    }

    private static func isValidID(_ id: String) -> Bool {
        (10...200).contains(id.count) &&
        id.unicodeScalars.allSatisfy {
            CharacterSet(charactersIn:
                "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789_-").contains($0)
        }
    }

    private func endpoint(for fileID: String? = nil, query: [URLQueryItem]) throws -> URL {
        guard fileID == nil || Self.isValidID(fileID!) else {
            throw NativeCinemaPublicDriveError.invalidFolder
        }
        var url = URLComponents()
        url.scheme = "https"
        url.host = "www.googleapis.com"
        url.path = "/drive/v3/files" + (fileID.map { "/" + $0 } ?? "")
        url.queryItems = query + [URLQueryItem(name: "key", value: key)]
        guard let result = url.url else { throw NativeCinemaPublicDriveError.badResponse }
        return result
    }

    private func request(_ url: URL, resourceKeys: [NativeCinemaPublicDriveEntry]) -> URLRequest {
        var request = URLRequest(url: url)
        request.timeoutInterval = 45
        request.cachePolicy = .reloadIgnoringLocalCacheData
        request.setValue(Bundle.main.bundleIdentifier ?? "com.tifloacosta.app",
                         forHTTPHeaderField: "X-Ios-Bundle-Identifier")
        let keys = resourceKeys.compactMap { item -> String? in
            guard Self.isValidID(item.id),
                  let key = item.resourceKey, Self.isValidID(key) else { return nil }
            return item.id + "/" + key
        }
        if !keys.isEmpty {
            request.setValue(keys.joined(separator: ","), forHTTPHeaderField: "X-Goog-Drive-Resource-Keys")
        }
        return request
    }

    private func validated(_ response: URLResponse, body: Data = Data()) throws {
        guard let http = response as? HTTPURLResponse,
              http.url?.scheme == "https", http.url?.host == "www.googleapis.com" else {
            throw NativeCinemaPublicDriveError.badResponse
        }
        if let failure = NativeCinemaDriveHTTP.failure(status: http.statusCode, body: body) {
            throw failure
        }
    }

    private struct ShortcutPolicy {
        let parent: String
        let alias: String
        let folder: Bool
        let binding: String?
    }
    private static let latinoPolicies: [ShortcutPolicy] = [
        .init(parent: "1DEmHUN-xBHxhTlfyYVFGvPW9SThjpSiZ", alias: "17GZZao6FwH587yIJyUWO5exe0Z73RdEr", folder: true, binding: "888a17cc67457a75ad26b719be1b3cffca7a88c71ed612a91541d0b32ad00632"),
        .init(parent: "174ImEyuBXGi-vojXkKTZ-xZpD1W_etiO", alias: "1VbQc07vPHPZQuy7wzzlK5lUnXOZFCXyX", folder: true, binding: "3f0a11412c85b289bac1236347a6a7d28fee5c3fedda2e643e8a0704f870041c"),
        .init(parent: "174ImEyuBXGi-vojXkKTZ-xZpD1W_etiO", alias: "1ys-vyz4idwHMElbpeADiwyJPRXqz3egN", folder: true, binding: "204fa37a6fc55315814cddabf79ea126beee37b16a210736613cb7f172d13995"),
        .init(parent: "1Pbrolzpg7zcRNWXkA8NXerouwC_QUoPX", alias: "12LUl5iP7lcgZUJnutlZ46wen31-8eu9Z", folder: true, binding: nil),
        .init(parent: "1Of68gI_DTRW_qnZk2ANEbu5xtV4FlU8Q", alias: "1_O-8s6awur8s3-QdjAmFGQiTA5B89oTS", folder: true, binding: "807db62bacbebd8930044218b9a8279a895ab8078a4d6cb0f55444f397daa329"),
        .init(parent: "1jy2k1_LbEXbyikNpe_lRzABhOj4nqbUP", alias: "1EYiOXwRPZSTPNKf0Qj2fKvDTavH_x6Lx", folder: true, binding: "7cdb2974b9c67b92b5bc6db487861a1f911136a6effc3f61c91f877c56c260e0"),
        .init(parent: "12TREBBwe_dcVorRwunT3eVF-drbRhS9I", alias: "1rOyDk16PdH92fz5NpM0jcEIgF3qPfr0c", folder: false, binding: nil),
        .init(parent: "12TREBBwe_dcVorRwunT3eVF-drbRhS9I", alias: "1LbxhSjxuxxLRTYr0t3GTcBJ2w9Ns3sjP", folder: false, binding: nil),
        .init(parent: "1pgAy6t3BSFpRrNxqu2u_fbVdd7afc-A7", alias: "1Fws7_AkPIxLlYVn759ncwTRZFl9o39RR", folder: false, binding: "1ee5bddd75d4a8fcb0782ab1db3b9111d97894bac9840d1091d5adf301012fd1"),
        .init(parent: "1pgAy6t3BSFpRrNxqu2u_fbVdd7afc-A7", alias: "1hDRCaBccXcm1sHjb7GeySjRo5w4ANK92", folder: false, binding: "e79ec320cac57af7eb4a4ce65b8a99af3b904117e7500a7f25dc051e39b10041"),
        .init(parent: "1SipnhsAP4k91valcRGFjsNoZRBXMS62a", alias: "1AzxSTd8iyL7RWcbG_1Qr7IKo9waq3c15", folder: true, binding: "cb45e00cf5dda0334dac947c6265d54a4c9a3b344fbd5fe2ef5086182c396f3b"),
        .init(parent: "1SipnhsAP4k91valcRGFjsNoZRBXMS62a", alias: "1Iy0gyvt5tHGdcKhZHJ45e5NAgRSFunW7", folder: true, binding: "e0ca48ce59d80073e18b1445ad3ebb857c21b340691973c4af6a16e3deb9cbba")
    ]
    private static func digest(_ value: String) -> String {
        SHA256.hash(data: Data(value.utf8)).map { String(format: "%02x", $0) }.joined()
    }

    private func resolveApprovedShortcut(_ value: [String: Any], policy: ShortcutPolicy,
                                         ancestors: [NativeCinemaPublicDriveEntry]) async throws -> NativeCinemaPublicDriveEntry {
        guard let details = value["shortcutDetails"] as? [String: Any],
              let target = details["targetId"] as? String, Self.isValidID(target),
              let targetMime = details["targetMimeType"] as? String,
              (targetMime == "application/vnd.google-apps.folder") == policy.folder,
              let binding = policy.binding,
              Self.digest(policy.alias + "\n" + target) == binding else {
            throw NativeCinemaPublicDriveError.badResponse
        }
        let aliasResource = (value["resourceKey"] as? String).flatMap { Self.isValidID($0) ? $0 : nil }
        let aliasEntry = NativeCinemaPublicDriveEntry(id: policy.alias, name: "", isFolder: false, size: nil, resourceKey: aliasResource)
        let aliasURL = try endpoint(for: policy.alias, query: [
            URLQueryItem(name: "fields", value: "id,mimeType,parents,trashed,shortcutDetails(targetId,targetMimeType,targetResourceKey)"),
            URLQueryItem(name: "supportsAllDrives", value: "true")
        ])
        let (aliasData, aliasResponse) = try await session.data(for: request(aliasURL, resourceKeys: ancestors + [aliasEntry]))
        try validated(aliasResponse, body: aliasData)
        guard aliasData.count < Self.metadataLimit,
              let alias = try JSONSerialization.jsonObject(with: aliasData) as? [String: Any],
              alias["id"] as? String == policy.alias,
              alias["mimeType"] as? String == "application/vnd.google-apps.shortcut",
              alias["trashed"] as? Bool != true,
              let current = alias["shortcutDetails"] as? [String: Any],
              current["targetId"] as? String == target, current["targetMimeType"] as? String == targetMime else {
            throw NativeCinemaPublicDriveError.badResponse
        }
        if let parents = alias["parents"] as? [String], !parents.isEmpty, !parents.contains(policy.parent) {
            throw NativeCinemaPublicDriveError.badResponse
        }
        let resource = ((current["targetResourceKey"] as? String) ?? (details["targetResourceKey"] as? String)).flatMap { Self.isValidID($0) ? $0 : nil }
        let placeholder = NativeCinemaPublicDriveEntry(id: target, name: "", isFolder: policy.folder, size: nil, resourceKey: resource)
        let url = try endpoint(for: target, query: [
            URLQueryItem(name: "fields", value: "id,name,mimeType,trashed,size,resourceKey,capabilities(canDownload,canListChildren)"),
            URLQueryItem(name: "supportsAllDrives", value: "true")
        ])
        let (data, response) = try await session.data(for: request(url, resourceKeys: ancestors + [placeholder]))
        try validated(response, body: data)
        guard data.count < Self.metadataLimit,
              let meta = try JSONSerialization.jsonObject(with: data) as? [String: Any],
              meta["id"] as? String == target, meta["mimeType"] as? String == targetMime,
              meta["trashed"] as? Bool != true,
              let original = meta["name"] as? String, !original.isEmpty, original.count < 500 else {
            throw NativeCinemaPublicDriveError.badResponse
        }
        let size = (meta["size"] as? String).flatMap(Int64.init) ?? (meta["size"] as? NSNumber)?.int64Value
        let key = (meta["resourceKey"] as? String).flatMap { Self.isValidID($0) ? $0 : nil } ?? resource
        let result = NativeCinemaPublicDriveEntry(id: target,
            name: policy.folder ? (value["name"] as? String ?? original) : original,
            isFolder: policy.folder, size: size, resourceKey: key)
        if !policy.folder {
            guard result.isSupportedMedia,
                  (meta["capabilities"] as? [String: Any])?["canDownload"] as? Bool == true else {
                throw NativeCinemaPublicDriveError.denied
            }
        }
        return result
    }

    func listFolder(_ folder: NativeCinemaPublicDriveEntry,
                    ancestors: [NativeCinemaPublicDriveEntry] = [],
                    cursor: String? = nil, pageSize: Int = 100) async throws -> NativeCinemaPublicDrivePage {
        guard folder.isFolder, Self.isValidID(folder.id),
              cursor == nil || (cursor!.count < 2048 && !cursor!.isEmpty) else {
            throw NativeCinemaPublicDriveError.invalidFolder
        }
        let folderName = folder.id
        var query = [
            URLQueryItem(name: "q", value: "'\(folderName)' in parents and trashed = false"),
            URLQueryItem(name: "fields", value:
                "nextPageToken,incompleteSearch,files(id,name,mimeType,size,resourceKey,shortcutDetails(targetId,targetMimeType,targetResourceKey))"),
            URLQueryItem(name: "pageSize", value: String(min(1000, max(1, pageSize)))),
            URLQueryItem(name: "supportsAllDrives", value: "true"),
            URLQueryItem(name: "includeItemsFromAllDrives", value: "true")
        ]
        if let cursor { query.append(URLQueryItem(name: "pageToken", value: cursor)) }
        let url = try endpoint(query: query)
        let (data, response) = try await session.data(for: request(
            url, resourceKeys: ancestors + [folder]))
        try validated(response, body: data)
        guard data.count < Self.metadataLimit,
              let root = try JSONSerialization.jsonObject(with: data) as? [String: Any],
              let records = root["files"] as? [[String: Any]] else {
            throw NativeCinemaPublicDriveError.badResponse
        }
        let latinoRoot = Self.publisherRoot(for: "audesc-latino")?.id
        let isLatino = (ancestors.first?.id ?? folder.id) == latinoRoot
        var entries: [NativeCinemaPublicDriveEntry] = []
        var incomplete = root["incompleteSearch"] as? Bool ?? false
        for value in records {
            guard let id = value["id"] as? String, Self.isValidID(id),
                  let name = value["name"] as? String, !name.isEmpty, name.count < 500 else {
                incomplete = true
                continue
            }
            if value["mimeType"] as? String == "application/vnd.google-apps.shortcut" {
                if isLatino && folder.id == latinoRoot &&
                    (value["shortcutDetails"] as? [String: Any])?["targetMimeType"] as? String == "application/vnd.google-apps.folder" &&
                    Self.digest(id) == "335bf5292bec20701bbdbe4bafc9397ac5252e285f795bf9fdd88ad1baa535e7" {
                    continue
                }
                guard isLatino, let policy = Self.latinoPolicies.first(where: { $0.parent == folder.id && $0.alias == id }) else {
                    incomplete = true
                    continue
                }
                guard let details = value["shortcutDetails"] as? [String: Any],
                      let targetMime = details["targetMimeType"] as? String,
                      (targetMime == "application/vnd.google-apps.folder") == policy.folder else {
                    incomplete = true
                    continue
                }
                if policy.binding == nil { continue }
                do {
                    let resolved = try await resolveApprovedShortcut(value, policy: policy, ancestors: ancestors + [folder])
                    if !entries.contains(where: { $0.id == resolved.id }) { entries.append(resolved) }
                } catch is CancellationError { throw CancellationError() }
                catch { incomplete = true }
                continue
            }
            let isFolder = value["mimeType"] as? String == "application/vnd.google-apps.folder"
            let size = (value["size"] as? String).flatMap(Int64.init) ?? (value["size"] as? NSNumber)?.int64Value
            let key = (value["resourceKey"] as? String).flatMap { Self.isValidID($0) ? $0 : nil }
            let item = NativeCinemaPublicDriveEntry(id: id, name: name, isFolder: isFolder, size: size, resourceKey: key)
            if let index = entries.firstIndex(where: { $0.id == id }) { entries[index] = item }
            else { entries.append(item) }
        }
        return NativeCinemaPublicDrivePage(entries: entries,
            nextCursor: root["nextPageToken"] as? String, incomplete: incomplete)
    }

    /// Bounded full download is the fallback when progressive access is not
    /// available. Respect cell-data preferences and clean up temp files.
    func download(_ item: NativeCinemaPublicDriveEntry,
                  ancestors: [NativeCinemaPublicDriveEntry],
                  allowsCellular: Bool) async throws -> URL {
        guard !item.isFolder, item.isSupportedMedia else {
            throw NativeCinemaPublicDriveError.unsupported
        }
        if let size = item.size, size > Self.sizeLimit {
            throw NativeCinemaPublicDriveError.oversized
        }
        let url = try endpoint(
            for: item.id, query: [URLQueryItem(name: "alt", value: "media")]
        )
        var req = request(url, resourceKeys: ancestors + [item])
        req.allowsCellularAccess = allowsCellular
        let (file, response) = try await session.download(for: req)
        var errorBody = Data()
        if let http = response as? HTTPURLResponse, !(200..<300).contains(http.statusCode),
           let handle = try? FileHandle(forReadingFrom: file) {
            defer { try? handle.close() }
            errorBody = (try? handle.read(upToCount: 64 * 1024 + 1)) ?? Data()
        }
        try validated(response, body: errorBody)
        let size = (try FileManager.default.attributesOfItem(
            atPath: file.path)[.size] as? NSNumber)?.int64Value ?? 0
        guard size > 0, size <= Self.sizeLimit else {
            throw NativeCinemaPublicDriveError.oversized
        }
        let parent = FileManager.default.temporaryDirectory
            .appendingPathComponent(UUID().uuidString, isDirectory: true)
        try FileManager.default.createDirectory(
            at: parent, withIntermediateDirectories: true
        )
        let safeName = UUID().uuidString + "." +
            (item.name as NSString).pathExtension.lowercased()
        let destination = parent.appendingPathComponent(safeName)
        do {
            try FileManager.default.moveItem(at: file, to: destination)
            return destination
        } catch {
            try? FileManager.default.removeItem(at: parent)
            throw error
        }
    }

}


// Search only within the configured publisher roots. Completed metadata
// snapshots stay on this device, without resource keys, cursors or media.
// Every selected result must be resolved again through the live folder tree.
struct NativeCinemaDriveSearchHit: Identifiable, Codable, Sendable {
    let sourceID: String
    let entry: NativeCinemaPublicDriveEntry
    let path: [NativeCinemaPublicDriveEntry]
    let pageCursor: String?
    var id: String { sourceID + ":" + entry.id }
}
struct NativeCinemaDriveSearchResult: Sendable {
    var hits: [NativeCinemaDriveSearchHit] = []
    var incomplete = false
    var stale = false
}

actor NativeCinemaDriveIndex {
    static let shared = NativeCinemaDriveIndex()
    private struct Cursor: Hashable {
        let folderID: String
        let token: String?
    }
    private struct Pending {
        let path: [NativeCinemaPublicDriveEntry]
        let token: String?
    }
    private struct Snapshot {
        let rootID: String
        let started: Date
        var completed: Date?
        var queue: [Pending]
        var offset = 0
        var seenFolders: Set<String>
        var pages = Set<Cursor>()
        var hits: [String: NativeCinemaDriveSearchHit] = [:]
        var failed = false
    }
    private struct StoredIndex: Codable {
        let rootID: String
        let date: Date
        let hits: [NativeCinemaDriveSearchHit]
    }
    private struct CentralIndex: Decodable {
        let schema: Int
        let sourceID: String
        let rootID: String
        let generatedAt: String
        let complete: Bool
        let hits: [NativeCinemaDriveSearchHit]
    }
    private var snapshots: [String: Snapshot] = [:]
    private var active = Set<String>()
    private var centralChecked: [String: Date] = [:]
    private var centralLoaded = Set<String>()
    private enum CentralIndexFailure: String, Error { case configuration, http, decoding, metadata, entry }
    private let centralLogger = Logger(subsystem: "com.tifloacosta.app", category: "MulticinesIndex")

    /// Opt-in only. No central endpoint is configured until the owner authorizes
    /// publishing the metadata. The on-device index works independently.
    private func fetchCentral(_ sourceID: String, rootID: String) async throws -> Snapshot? {
        guard let raw = Bundle.main.object(forInfoDictionaryKey: "TifloCinemaCentralIndexBaseURL") as? String,
              !raw.isEmpty,
              let base = URL(string: raw), base.scheme == "https",
              ["tifloacosta.com", "www.tifloacosta.com", "multicines.tifloacosta.com"].contains(base.host ?? ""),
              base.port == nil || base.port == 443,
              base.path == "/multicines-indice/" || base.path == "/multicines-indice",
              base.user == nil, base.password == nil, base.query == nil, base.fragment == nil,
              ["audesc-es", "audesc-latino"].contains(sourceID) else { throw CentralIndexFailure.configuration }
        let url = base.appendingPathComponent(sourceID + ".json")
        var request = URLRequest(url: url)
        request.timeoutInterval = 30
        request.setValue("application/json", forHTTPHeaderField: "Accept")
        let configuration = URLSessionConfiguration.ephemeral
        configuration.timeoutIntervalForResource = 60
        let session = URLSession(configuration: configuration, delegate: NativeCinemaPublicDriveRedirects(), delegateQueue: nil)
        defer { session.invalidateAndCancel() }
        let (data, response) = try await session.data(for: request)
        guard let http = response as? HTTPURLResponse, http.statusCode == 200,
              http.url == url, data.count <= 64 * 1024 * 1024 else {
            throw CentralIndexFailure.http
        }
        let value: CentralIndex
        do { value = try JSONDecoder().decode(CentralIndex.self, from: data) }
        catch { throw CentralIndexFailure.decoding }
        let formatter = ISO8601DateFormatter()
        formatter.formatOptions = [.withInternetDateTime, .withFractionalSeconds]
        guard value.schema == 1, value.complete, value.sourceID == sourceID,
              value.rootID == rootID,
              let date = formatter.date(from: value.generatedAt) ?? ISO8601DateFormatter().date(from: value.generatedAt),
              date <= Date(), Date().timeIntervalSince(date) < 12 * 3600 else {
            throw CentralIndexFailure.metadata
        }
        func valid(_ item: NativeCinemaPublicDriveEntry) -> Bool {
            !item.name.isEmpty && item.name.count < 500 && item.resourceKey == nil &&
            (10...200).contains(item.id.count) &&
            item.id.range(of: "^[A-Za-z0-9_-]+$", options: .regularExpression) != nil
        }
        var hits: [String: NativeCinemaDriveSearchHit] = [:]
        for hit in value.hits {
            guard hit.sourceID == sourceID, hit.pageCursor == nil, valid(hit.entry),
                  !hit.entry.isFolder, hit.entry.isSupportedMedia,
                  hit.path.first?.id == rootID, !hit.path.isEmpty,
                  hit.path.allSatisfy({ $0.isFolder && valid($0) }),
                  Set(hit.path.map(\.id)).count == hit.path.count,
                  hits[hit.entry.id] == nil else { throw CentralIndexFailure.entry }
            hits[hit.entry.id] = hit
        }
        return Snapshot(rootID: rootID, started: date, completed: date,
                        queue: [], seenFolders: [], hits: hits)
    }

    private static func storageURL(_ sourceID: String) throws -> URL {
        guard ["audesc-es", "audesc-latino"].contains(sourceID) else {
            throw NativeCinemaPublicDriveError.invalidFolder
        }
        let base = try FileManager.default.url(for: .cachesDirectory, in: .userDomainMask,
                                               appropriateFor: nil, create: true)
        return base.appendingPathComponent("cinema-drive-index-v1-" + sourceID + ".json")
    }
    struct CacheCleanupResult: Sendable {
        let remaining: Int64
        let removed: Int64
        let skipped: Bool
        let failed: Bool
    }

    /// The actor owns the exact regenerable public index files. Never remove
    /// media, personal library contents, offline downloads or other caches here.
    func manageCache(clear: Bool) -> CacheCleanupResult {
        guard active.isEmpty else {
            return CacheCleanupResult(remaining: 0, removed: 0, skipped: true, failed: false)
        }
        let manager = FileManager.default
        var removed: Int64 = 0
        var remaining: Int64 = 0
        var failed = false
        for sourceID in ["audesc-es", "audesc-latino"] {
            guard let url = try? Self.storageURL(sourceID) else { failed = true; continue }
            do {
                let attributes = try manager.attributesOfItem(atPath: url.path)
                guard attributes[.type] as? FileAttributeType == .typeRegular,
                      let size = (attributes[.size] as? NSNumber)?.int64Value else {
                    failed = true
                    continue
                }
                if clear {
                    do {
                        try manager.removeItem(at: url)
                        removed += size
                    } catch {
                        failed = true
                        remaining += size
                    }
                } else {
                    remaining += size
                }
            } catch {
                let ns = error as NSError
                if ns.domain != NSCocoaErrorDomain || ![NSFileNoSuchFileError, NSFileReadNoSuchFileError].contains(ns.code) { failed = true }
            }
        }
        if clear {
            snapshots.removeAll()
            centralChecked.removeAll()
            centralLoaded.removeAll()
        }
        return CacheCleanupResult(remaining: remaining, removed: removed, skipped: false, failed: failed)
    }

    private static func withoutKey(_ item: NativeCinemaPublicDriveEntry) -> NativeCinemaPublicDriveEntry {
        NativeCinemaPublicDriveEntry(id: item.id, name: item.name, isFolder: item.isFolder,
                                     size: item.size, resourceKey: nil)
    }
    private func readComplete(_ sourceID: String, rootID: String) -> Snapshot? {
        guard let url = try? Self.storageURL(sourceID),
              let data = try? Data(contentsOf: url, options: .mappedIfSafe),
              let value = try? JSONDecoder().decode(StoredIndex.self, from: data),
              value.rootID == rootID, value.date <= Date(),
              Date().timeIntervalSince(value.date) <= 86_400 else { return nil }
        var entries: [String: NativeCinemaDriveSearchHit] = [:]
        for hit in value.hits where hit.sourceID == sourceID && hit.path.first?.id == rootID {
            entries[hit.entry.id] = hit
        }
        return Snapshot(rootID: rootID, started: value.date, completed: value.date,
                        queue: [], seenFolders: [], hits: entries)
    }
    private func storeComplete(_ snapshot: Snapshot, sourceID: String) {
        guard let date = snapshot.completed, !snapshot.failed,
              let url = try? Self.storageURL(sourceID) else { return }
        let hits = snapshot.hits.values.map {
            NativeCinemaDriveSearchHit(sourceID: sourceID, entry: Self.withoutKey($0.entry),
                path: $0.path.map(Self.withoutKey), pageCursor: nil)
        }
        let value = StoredIndex(rootID: snapshot.rootID, date: date, hits: hits)
        if let data = try? JSONEncoder().encode(value) {
            try? data.write(to: url, options: [.atomic, .completeFileProtection])
        }
    }

    func search(sourceID: String, query: String, kind: AccessibleCinemaKind,
                refresh: Bool = false,
                progress: @MainActor @Sendable (NativeCinemaDriveSearchResult, Int) -> Void) async throws -> NativeCinemaDriveSearchResult {
        guard let root = NativeCinemaPublicDrive.publisherRoot(for: sourceID) else {
            throw NativeCinemaPublicDriveError.invalidFolder
        }
        let term = query.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !term.isEmpty else { return NativeCinemaDriveSearchResult() }
        // Wait for a cancelled prior search to release this same root.
        while active.contains(sourceID) {
            try await Task.sleep(nanoseconds: 100_000_000)
        }
        try Task.checkCancellation()
        active.insert(sourceID)
        defer { active.remove(sourceID) }
        let centralConfigured = !(Bundle.main.object(forInfoDictionaryKey: "TifloCinemaCentralIndexBaseURL") as? String ?? "").isEmpty
        if refresh || Date().timeIntervalSince(centralChecked[sourceID] ?? .distantPast) >= 900 {
            centralChecked[sourceID] = Date()
            centralLoaded.remove(sourceID)
            do {
                if let central = try await fetchCentral(sourceID, rootID: root.id) {
                    try Task.checkCancellation()
                    // The validated publisher index is authoritative over a local crawl.
                    snapshots[sourceID] = central
                    centralLoaded.insert(sourceID)
                    storeComplete(central, sourceID: sourceID)
                }
            } catch {
                if Task.isCancelled { throw CancellationError() }
                // Do not suppress a new attempt for 15 minutes after a failure.
                centralChecked.removeValue(forKey: sourceID)
                let reason = (error as? CentralIndexFailure)?.rawValue ??
                    (error as? URLError).map { "network-" + String($0.errorCode) } ?? "other"
                centralLogger.error("Index \(sourceID, privacy: .public): \(reason, privacy: .public)")
                // A failed central endpoint is never interpreted as an empty catalogue.
            }
        }
        let stored = snapshots[sourceID]?.completed != nil ? nil : readComplete(sourceID, rootID: root.id)
        let previous = snapshots[sourceID] ?? stored
        let lastComplete = previous?.completed != nil ? previous : stored
        let fresh = previous?.completed.map { Date().timeIntervalSince($0) < 900 } ?? false
        let centralFresh = centralChecked[sourceID].map { Date().timeIntervalSince($0) < 900 } == true &&
            centralLoaded.contains(sourceID) &&
            (previous?.completed.map { Date().timeIntervalSince($0) < 12 * 3600 } ?? false)
        let usable = previous?.rootID == root.id &&
            (fresh || centralFresh || (previous?.completed == nil && previous?.failed == false &&
                Date().timeIntervalSince(previous?.started ?? .distantPast) < 900))
        var state = ((!refresh || centralFresh) && usable ? previous : nil) ?? Snapshot(
            rootID: root.id, started: Date(), queue: [Pending(path: [root], token: nil)],
            seenFolders: [root.id])
        let prepared = NativeCinemaRules.PreparedQuery(term)
        func result(_ state: Snapshot, incomplete: Bool) -> NativeCinemaDriveSearchResult {
            var uncertain = incomplete
            let matches = state.hits.values.filter { hit in
                guard prepared.matches([hit.entry.name] + hit.path.dropFirst().map(\.name)) else { return false }
                let category = Self.searchCategory(path: hit.path)
                if kind != .all && category == nil {
                    // Unknown categories must not silently hide a matching title.
                    uncertain = true
                }
                return kind == .all || category == nil || kind == category
            }.sorted {
                let order = $0.entry.name.localizedStandardCompare($1.entry.name)
                return order == .orderedSame ? $0.id < $1.id : order == .orderedAscending
            }
            let ranked = NativeCinemaRules.ranked(matches, query: term) { hit in
                [(hit.entry.name as NSString).deletingPathExtension] + hit.path.dropFirst().map(\.name)
            }
            return NativeCinemaDriveSearchResult(hits: ranked, incomplete: uncertain)
        }
        if state.completed != nil {
            snapshots[sourceID] = state
            var found = result(state, incomplete: state.failed)
            if centralConfigured && !centralFresh {
                found.stale = true
            } else if centralFresh, let completed = state.completed,
               Date().timeIntervalSince(completed) >= 7 * 3600 {
                found.stale = true
            }
            return found
        }
        // Ordinary title searches never crawl thousands of Drive pages.
        // Keep the last complete snapshot when the central index is unavailable.
        if centralConfigured || !refresh {
            if let lastComplete {
                var cached = result(lastComplete, incomplete: true)
                cached.stale = true
                return cached
            }
            throw NativeCinemaPublicDriveError.unavailable
        }
         defer {
            // Keep the checkpoint even on cancellation; resume on next query.
            snapshots[sourceID] = state
        }
        let service = try NativeCinemaPublicDrive()
        // Explicit legacy refresh only: bounded work, partial status and checkpoint.
        let passStart = ContinuousClock.now
        let initialPageCount = state.pages.count
        var lastPartialUpdate = ContinuousClock.now
        var sentPartialUpdate = false
        while state.offset < state.queue.count {
            try Task.checkCancellation()
            if state.pages.count - initialPageCount >= 12 || passStart.duration(to: .now) >= .seconds(10) {
                return result(state, incomplete: true)
            }
            let pending = state.queue[state.offset]
            guard let folder = pending.path.last else { state.offset += 1; continue }
            let cursor = Cursor(folderID: folder.id, token: pending.token)
            if state.pages.contains(cursor) {
                state.failed = true
                state.offset += 1
                continue
            }
            let page: NativeCinemaPublicDrivePage
            do {
                page = try await Self.listPage(service, pending: pending, folder: folder)
            } catch {
                if Task.isCancelled || (error as? URLError)?.code == .cancelled { throw CancellationError() }
                if state.pages.isEmpty {
                    if let failure = error as? NativeCinemaPublicDriveError,
                       failure == .denied || failure == .noLongerAvailable {
                        if let url = try? Self.storageURL(sourceID) { try? FileManager.default.removeItem(at: url) }
                        snapshots.removeValue(forKey: sourceID)
                        state.failed = true
                        throw error
                    }
                    if let lastComplete {
                        var cached = result(lastComplete, incomplete: true)
                        cached.stale = true
                        return cached
                    }
                    throw error
                }
                state.failed = true
                state.offset += 1
                continue
            }
            try Task.checkCancellation()
            state.pages.insert(cursor)
            state.offset += 1
            if page.incomplete { state.failed = true }
            for entry in page.entries {
                if entry.isFolder {
                    if state.seenFolders.insert(entry.id).inserted {
                        state.queue.append(Pending(path: pending.path + [entry], token: nil))
                    }
                } else if entry.isSupportedMedia {
                    state.hits[entry.id] = NativeCinemaDriveSearchHit(sourceID: sourceID,
                        entry: entry, path: pending.path, pageCursor: pending.token)
                }
            }
            if let next = page.nextCursor, !next.isEmpty {
                if state.pages.contains(Cursor(folderID: folder.id, token: next)) {
                    state.failed = true
                } else {
                    state.queue.append(Pending(path: pending.path, token: next))
                }
            }
            // Release processed path arrays as the queue grows.
            if state.offset >= 256 {
                state.queue.removeFirst(state.offset)
                state.offset = 0
            }
            // Publish partial matches as the traversal progresses, not just at completion.
            let updateTime = ContinuousClock.now
            if !sentPartialUpdate || state.offset == state.queue.count ||
                (state.pages.count % 5 == 0 && lastPartialUpdate.duration(to: updateTime) >= .seconds(1)) {
                sentPartialUpdate = true
                lastPartialUpdate = updateTime
                await progress(result(state, incomplete: true), state.pages.count)
            }
        }
        if !state.failed {
            state.completed = Date()
            state.queue = []
            state.offset = 0
            storeComplete(state, sourceID: sourceID)
        }
        return result(state, incomplete: state.failed)
    }
    private static func listPage(_ service: NativeCinemaPublicDrive, pending: Pending,
                                 folder: NativeCinemaPublicDriveEntry) async throws -> NativeCinemaPublicDrivePage {
        for attempt in 0..<3 {
            try Task.checkCancellation()
            do {
                return try await service.listFolder(folder, ancestors: Array(pending.path.dropLast()),
                                                    cursor: pending.token, pageSize: 500)
            } catch {
                if Task.isCancelled || (error as? URLError)?.code == .cancelled { throw CancellationError() }
                let temporary = (error as? NativeCinemaPublicDriveError) == .unavailable ||
                    [.timedOut, .networkConnectionLost, .cannotConnectToHost].contains((error as? URLError)?.code ?? .unknown)
                guard temporary, attempt < 2 else { throw error }
                try await Task.sleep(nanoseconds: UInt64(attempt + 1) * 1_000_000_000)
            }
        }
        throw NativeCinemaPublicDriveError.unavailable
    }

    private static func searchCategory(path: [NativeCinemaPublicDriveEntry]) -> AccessibleCinemaKind? {
        for folder in path.dropFirst().reversed() {
            let name = folder.name.folding(options: [.caseInsensitive, .diacriticInsensitive], locale: Locale(identifier: "es"))
            if name.contains("documental") { return .documentary }
            if name.contains("cortometraje") || name.contains("cortos") { return .short }
            if name.contains("series") { return .series }
            if name.contains("pelicula") || name.contains("cine por orden") { return .film }
        }
        return nil
    }
}

extension NativeCinemaPublicDrive {
    /// Resolve from the approved root using fresh parent listings. Never play
    /// solely from a cached file ID or an expired page token.
    func resolveSearchHit(_ hit: NativeCinemaDriveSearchHit) async throws
        -> (path: [NativeCinemaPublicDriveEntry], entry: NativeCinemaPublicDriveEntry) {
        guard let root = Self.publisherRoot(for: hit.sourceID),
              hit.path.first?.id == root.id else { throw NativeCinemaPublicDriveError.invalidFolder }
        var path = [root]
        let targets = Array(hit.path.dropFirst()) + [hit.entry]
        for (index, target) in targets.enumerated() {
            guard let folder = path.last else { throw NativeCinemaPublicDriveError.invalidFolder }
            var cursor: String?
            var seen = Set<String>()
            var found: NativeCinemaPublicDriveEntry?
            repeat {
                try Task.checkCancellation()
                let page = try await listFolder(folder, ancestors: Array(path.dropLast()), cursor: cursor, pageSize: 500)
                if let entry = page.entries.first(where: { $0.id == target.id }) { found = entry; break }
                cursor = page.nextCursor
                if let cursor, !seen.insert(cursor).inserted { throw NativeCinemaPublicDriveError.badResponse }
            } while cursor != nil
            guard let found else { throw NativeCinemaPublicDriveError.noLongerAvailable }
            if index == targets.count - 1 {
                guard found.isSupportedMedia, !found.isFolder else { throw NativeCinemaPublicDriveError.unsupported }
                return (path, found)
            }
            guard found.isFolder else { throw NativeCinemaPublicDriveError.invalidFolder }
            path.append(found)
        }
        throw NativeCinemaPublicDriveError.invalidFolder
    }

    /// Individual copy explicitly requested by the user. Revalidate the
    /// publisher's root, live membership and per-file download capability.
    func downloadAuthorizedCopy(_ hit: NativeCinemaDriveSearchHit, allowsCellular: Bool) async throws -> URL {
        let resolved = try await resolveSearchHit(hit)
        let entry = resolved.entry
        let url = try endpoint(for: entry.id, query: [
            URLQueryItem(name: "fields", value: "id,name,mimeType,trashed,size,capabilities(canDownload)"),
            URLQueryItem(name: "supportsAllDrives", value: "true")
        ])
        var req = request(url, resourceKeys: resolved.path + [entry])
        req.allowsCellularAccess = allowsCellular
        let (data, response) = try await session.data(for: req)
        try validated(response, body: data)
        guard data.count < Self.metadataLimit,
              let meta = try JSONSerialization.jsonObject(with: data) as? [String: Any],
              meta["id"] as? String == entry.id, meta["trashed"] as? Bool != true,
              (meta["capabilities"] as? [String: Any])?["canDownload"] as? Bool == true,
              let expected = (meta["size"] as? String).flatMap(Int64.init) ?? (meta["size"] as? NSNumber)?.int64Value,
              expected > 0, expected <= Self.sizeLimit else { throw NativeCinemaPublicDriveError.denied }
        let current = NativeCinemaPublicDriveEntry(id: entry.id, name: entry.name, isFolder: false,
                                                    size: expected, resourceKey: entry.resourceKey)
        let file = try await download(current, ancestors: resolved.path, allowsCellular: allowsCellular)
        do {
            try Task.checkCancellation()
            let size = (try FileManager.default.attributesOfItem(atPath: file.path)[.size] as? NSNumber)?.int64Value
            guard size == expected else { throw NativeCinemaPublicDriveError.badResponse }
            // The name is a single sanitized component, not a provider path.
            let name = (entry.name as NSString).lastPathComponent
                .replacingOccurrences(of: ":", with: "_")
                .replacingOccurrences(of: "/", with: "_")
            let destination = file.deletingLastPathComponent().appendingPathComponent(name)
            guard !name.isEmpty, name != ".", name != ".." else { throw NativeCinemaPublicDriveError.unsupported }
            if destination != file { try FileManager.default.moveItem(at: file, to: destination) }
            return destination
        } catch {
            try? FileManager.default.removeItem(at: file.deletingLastPathComponent())
            throw error
        }
    }

    func searchPublished(sourceID: String, query: String, kind: AccessibleCinemaKind,
                         refresh: Bool = false,
                         progress: @MainActor @Sendable (NativeCinemaDriveSearchResult, Int) -> Void = { _, _ in }) async throws -> NativeCinemaDriveSearchResult {
        try await NativeCinemaDriveIndex.shared.search(sourceID: sourceID, query: query, kind: kind,
                                                       refresh: refresh, progress: progress)
    }
}
