import AVFoundation
import Foundation
import OSLog
import UniformTypeIdentifiers

/// AVFoundation public-media bridge using its documented resource-loading API.
/// Every chunk is fetched through a bounded Google Drive Range request with
/// the iOS bundle identifier and resource-key header when required.
/// Never forwards a user's OAuth token or uses undocumented AVURLAsset headers.
final class NativeCinemaDriveResourceLoader: NSObject, AVAssetResourceLoaderDelegate {
    private let fileID: String
    private let fileExtension: String
    private let key: String
    private let resourceHeader: String?
    private let reportedLength: Int64?
    private let session: URLSession
    private let loaderQueue = DispatchQueue(label: "com.tifloacosta.cinema.drive-resource-loader")
    private var active: [ObjectIdentifier: Task<Void, Never>] = [:]
    private static let chunkLimit: Int64 = 256 * 1024
    private static let diagnostics = Logger(subsystem: "com.tifloacosta.app", category: "CinemaDrive")
    private let metricsLock = NSLock()
    private let sessionStart = ProcessInfo.processInfo.systemUptime
    private var requestsStarted = 0
    private var receivedBytes: Int64 = 0

    private func recordTransfer(bytes: Int, status: Int, offset: Int64, length: Int64, outcome: String) {
        let totals = metricsLock.withLock {
            receivedBytes += Int64(bytes)
            return (requestsStarted, receivedBytes)
        }
        guard outcome != "ok", outcome != "cancelled" else { return }
        let elapsed = Int(ProcessInfo.processInfo.systemUptime - sessionStart)
        Self.diagnostics.notice("Drive stream: outcome=\(outcome, privacy: .public) status=\(status, privacy: .public) sessionSeconds=\(elapsed, privacy: .public) requests=\(totals.0, privacy: .public) receivedBytes=\(totals.1, privacy: .public) offset=\(offset, privacy: .public) requestedBytes=\(length, privacy: .public)")
    }

    init?(item: NativeCinemaPublicDriveEntry,
          ancestors: [NativeCinemaPublicDriveEntry],
          allowsCellular: Bool) {
        guard !item.isFolder, item.isSupportedMedia,
              let key = NativeCinemaPublicDrive.configuredKey,
              item.id.range(of: #"^[A-Za-z0-9_-]{10,200}$"#,
                            options: .regularExpression) != nil else { return nil }
        self.fileID = item.id
        self.fileExtension = (item.name as NSString).pathExtension.lowercased()
        self.key = key
        self.reportedLength = item.size
        self.resourceHeader = (ancestors + [item]).compactMap { entry in
            guard let secret = entry.resourceKey else { return nil }
            return entry.id + "/" + secret
        }.joined(separator: ",")
        let configuration = URLSessionConfiguration.ephemeral
        configuration.allowsCellularAccess = allowsCellular
        configuration.requestCachePolicy = .reloadIgnoringLocalCacheData
        self.session = URLSession(configuration: configuration, delegate: NativeCinemaPublicDriveRedirects(), delegateQueue: nil)
        super.init()
    }

    func makeAsset() -> AVURLAsset {
        var parts = URLComponents()
        parts.scheme = "tiflocinema"
        parts.host = "google-drive"
        parts.path = "/media/" + fileID + "." + fileExtension
        let asset = AVURLAsset(url: parts.url!)
        asset.resourceLoader.setDelegate(self, queue: loaderQueue)
        return asset
    }

    private var googleURL: URL {
        var components = URLComponents()
        components.scheme = "https"
        components.host = "www.googleapis.com"
        components.path = "/drive/v3/files/" + fileID
        components.queryItems = [
            URLQueryItem(name: "alt", value: "media"),
            URLQueryItem(name: "key", value: key)
        ]
        return components.url!
    }

    private func fetch(offset: Int64, length: Int64) async throws -> (Data, Int64?) {
        // Retry before responding to AVFoundation, so no successful chunk is
        // delivered twice and the next byte offset remains unchanged.
        try await NativeCinemaDriveRetry.run {
            try await self.fetchOnce(offset: offset, length: length)
        }
    }

    private func fetchOnce(offset: Int64, length: Int64) async throws -> (Data, Int64?) {
        guard offset >= 0, length > 0, length <= Self.chunkLimit else {
            throw NativeCinemaPublicDriveError.badResponse
        }
        var request = URLRequest(url: googleURL)
        request.setValue("bytes=\(offset)-\(offset + length - 1)",
                         forHTTPHeaderField: "Range")
        request.setValue(Bundle.main.bundleIdentifier ?? "com.tifloacosta.app",
                         forHTTPHeaderField: "X-Ios-Bundle-Identifier")
        if let resourceHeader, !resourceHeader.isEmpty {
            request.setValue(resourceHeader,
                             forHTTPHeaderField: "X-Goog-Drive-Resource-Keys")
        }
        request.timeoutInterval = 30
        metricsLock.withLock { requestsStarted += 1 }
        var status = 0
        var bytes = 0
        var outcome = "invalid-response"
        defer { recordTransfer(bytes: bytes, status: status, offset: offset, length: length, outcome: outcome) }
        let data: Data
        let response: URLResponse
        do {
            (data, response) = try await session.data(for: request)
        } catch {
            if Task.isCancelled || (error as? URLError)?.code == .cancelled {
                outcome = "cancelled"
            } else if let code = (error as? URLError)?.code {
                outcome = "url-error-\(code.rawValue)"
            } else {
                outcome = "transport-error"
            }
            throw error
        }
        bytes = data.count
        status = (response as? HTTPURLResponse)?.statusCode ?? 0
        guard let http = response as? HTTPURLResponse,
              http.url?.scheme == "https", http.url?.host == "www.googleapis.com" else {
            throw NativeCinemaPublicDriveError.badResponse
        }
        if let failure = NativeCinemaDriveHTTP.failure(status: http.statusCode, body: data) {
            switch failure {
            case .temporarilyLimited: outcome = "provider-limit"
            case .unconfigured: outcome = "configuration"
            case .denied: outcome = "permission"
            case .noLongerAvailable: outcome = "not-available"
            default: outcome = "http-error"
            }
            throw failure
        }
        // For large media, refusing a 200 response avoids treating a
        // full-file transfer as a chunk or silently downloading the movie.
        guard http.statusCode == 206,
              !data.isEmpty, Int64(data.count) <= length else {
            throw NativeCinemaPublicDriveError.badResponse
        }
        let contentRange = http.value(forHTTPHeaderField: "Content-Range") ?? ""
        // Verify that the returned bytes actually start where AVFoundation
        // asked to read. A short response is only EOF at the declared total.
        let parts = contentRange.split(separator: " ")
        guard parts.count == 2, parts[0].lowercased() == "bytes" else {
            throw NativeCinemaPublicDriveError.badResponse
        }
        let bounds = parts[1].split(separator: "/")
        guard bounds.count == 2, let total = Int64(bounds[1]), total > 0 else {
            throw NativeCinemaPublicDriveError.badResponse
        }
        let interval = bounds[0].split(separator: "-")
        guard interval.count == 2, let first = Int64(interval[0]),
              let last = Int64(interval[1]), first == offset,
              last >= first, last < total, last - first + 1 == Int64(data.count),
              Int64(data.count) == length || last == total - 1 else {
            throw NativeCinemaPublicDriveError.badResponse
        }
        outcome = "ok"
        return (data, total)
    }

    func resourceLoader(_ resourceLoader: AVAssetResourceLoader,
                        shouldWaitForLoadingOfRequestedResource loadingRequest:
                            AVAssetResourceLoadingRequest) -> Bool {
        guard let url = loadingRequest.request.url,
              url.scheme == "tiflocinema",
              url.host == "google-drive",
              url.path == "/media/" + fileID + "." + fileExtension else {
            return false
        }
        let requestID = ObjectIdentifier(loadingRequest)
        active[requestID] = Task { [weak self] in
            guard let self else { return }
            do {
                let dataRequest = loadingRequest.dataRequest
                let initialOffset = max(0, max(dataRequest?.requestedOffset ?? 0,
                                               dataRequest?.currentOffset ?? 0))
                let wanted = Int64(max(0, dataRequest?.requestedLength ?? 0))
                // A content-information-only request still fetches one byte
                // to obtain the authoritative total via Content-Range.
                let count = dataRequest == nil ? 1 : wanted
                var offset = initialOffset
                let upper = initialOffset.addingReportingOverflow(count)
                guard !upper.overflow else {
                    throw NativeCinemaPublicDriveError.badResponse
                }
                var totalLength = self.reportedLength
                while offset < upper.partialValue {
                    try Task.checkCancellation()
                    let remaining = upper.partialValue - offset
                    let chunkSize = min(remaining, Self.chunkLimit)
                    let (chunk, remoteLength) = try await self.fetch(
                        offset: offset, length: chunkSize
                    )
                    if let remoteLength, remoteLength > 0 {
                        totalLength = remoteLength
                    }
                    let accepted = self.loaderQueue.sync { () -> Bool in
                        guard !loadingRequest.isCancelled else { return false }
                        if let information = loadingRequest.contentInformationRequest {
                            information.contentType =
                                UTType(filenameExtension: self.fileExtension)?.identifier ??
                                UTType.audio.identifier
                            information.contentLength = totalLength ?? 0
                            information.isByteRangeAccessSupported = true
                        }
                        dataRequest?.respond(with: chunk)
                        return true
                    }
                    if !accepted { break }
                    offset += Int64(chunk.count)
                    // Fewer bytes than requested means end of media.
                    if Int64(chunk.count) < chunkSize { break }
                }
                self.loaderQueue.async {
                    self.active.removeValue(forKey: requestID)
                    if !loadingRequest.isCancelled { loadingRequest.finishLoading() }
                }
            } catch {
                self.loaderQueue.async {
                    self.active.removeValue(forKey: requestID)
                    if !loadingRequest.isCancelled {
                        loadingRequest.finishLoading(with: error)
                    }
                }
            }
        }
        return true
    }

    func resourceLoader(_ resourceLoader: AVAssetResourceLoader,
                        didCancel loadingRequest: AVAssetResourceLoadingRequest) {
        active.removeValue(forKey: ObjectIdentifier(loadingRequest))?.cancel()
    }

    func cancel() {
        loaderQueue.sync {
            for task in active.values { task.cancel() }
            active.removeAll()
        }
        session.invalidateAndCancel()
    }

    deinit {
        session.invalidateAndCancel()
    }
}


/// Private authenticated range playback, separate from the public publisher route.
final class NativeCinemaPrivateCloudLoader: NSObject, AVAssetResourceLoaderDelegate {
    private let item: NativeCloudItem
    private let revision: UUID
    private let allowsCellular: Bool
    private let fileID = UUID().uuidString
    private let fileExtension: String
    private let total: Int64
    private let loaderQueue = DispatchQueue(label: "com.tifloacosta.cinema.private-cloud-loader")
    private var active: [ObjectIdentifier: Task<Void,Never>] = [:]
    private static let chunkLimit: Int64 = 256 * 1024

    @MainActor init?(item: NativeCloudItem, revision: UUID, allowsCellular: Bool) {
        let ext = (item.name as NSString).pathExtension.lowercased()
        guard item.provider.enabledForRelease, !item.isFolder,
              let size = item.size, size > 0,
              ["mp3","m4a","m4b","aac","wav","aif","aiff","caf","flac","mp4","m4v","mov"].contains(ext),
              NativeCloudAccountStore.shared.connected.contains(item.provider),
              NativeCloudAccountStore.shared.sessionRevision(for: item.provider) == revision else { return nil }
        self.item = item
        self.revision = revision
        self.allowsCellular = allowsCellular
        self.fileExtension = ext
        self.total = size
        super.init()
    }

    var isVideo: Bool { ["mp4","m4v","mov"].contains(fileExtension) }
    var reference: String { "private-cloud:" + NativeCinemaRecent.digest(item.provider.rawValue + ":" + item.id) }

    func makeAsset() -> AVURLAsset {
        var parts = URLComponents()
        parts.scheme = "tiflocinema"
        parts.host = "private-cloud"
        parts.path = "/media/" + fileID + "." + fileExtension
        let asset = AVURLAsset(url: parts.url!)
        asset.resourceLoader.setDelegate(self, queue: loaderQueue)
        return asset
    }

    @MainActor private func fetch(offset: Int64, length: Int64) async throws -> (Data, Int64?) {
        let accounts = NativeCloudAccountStore.shared
        guard accounts.connected.contains(item.provider), accounts.sessionRevision(for: item.provider) == revision else {
            throw NativeCloudStorageError.unauthorized
        }
        let token = try await accounts.validAccessToken(for: item.provider)
        let storage = try NativeCloudStorage(provider: item.provider, accessToken: token)
        guard accounts.sessionRevision(for: item.provider) == revision else { throw NativeCloudStorageError.unauthorized }
        let (data,total) = try await storage.cinemaRange(item, offset: offset, length: length, allowsCellular: allowsCellular)
        try Task.checkCancellation()
        guard accounts.connected.contains(item.provider), accounts.sessionRevision(for: item.provider) == revision else {
            throw NativeCloudStorageError.unauthorized
        }
        return (data,total)
    }

    func resourceLoader(_ resourceLoader: AVAssetResourceLoader,
                        shouldWaitForLoadingOfRequestedResource loadingRequest:
                            AVAssetResourceLoadingRequest) -> Bool {
        guard let url = loadingRequest.request.url,
              url.scheme == "tiflocinema",
              url.host == "private-cloud",
              url.path == "/media/" + fileID + "." + fileExtension else {
            return false
        }
        let requestID = ObjectIdentifier(loadingRequest)
        active[requestID] = Task { [weak self] in
            guard let self else { return }
            do {
                let dataRequest = loadingRequest.dataRequest
                let initialOffset = max(0, max(dataRequest?.requestedOffset ?? 0,
                                               dataRequest?.currentOffset ?? 0))
                let wanted = Int64(max(0, dataRequest?.requestedLength ?? 0))
                // A content-information-only request still fetches one byte
                // to obtain the authoritative total via Content-Range.
                let count = dataRequest == nil ? 1 : wanted
                var offset = initialOffset
                let upper = initialOffset.addingReportingOverflow(count)
                guard !upper.overflow else {
                    throw NativeCloudStorageError.invalidResponse
                }
                var totalLength = Optional(self.total)
                while offset < upper.partialValue {
                    try Task.checkCancellation()
                    let remaining = upper.partialValue - offset
                    let chunkSize = min(remaining, Self.chunkLimit, self.total - offset)
                    if chunkSize <= 0 { break }
                    let (chunk, remoteLength) = try await self.fetch(
                        offset: offset, length: chunkSize
                    )
                    if let remoteLength, remoteLength > 0 {
                        totalLength = remoteLength
                    }
                    let accepted = self.loaderQueue.sync { () -> Bool in
                        guard !loadingRequest.isCancelled else { return false }
                        if let information = loadingRequest.contentInformationRequest {
                            information.contentType =
                                UTType(filenameExtension: self.fileExtension)?.identifier ??
                                UTType.audio.identifier
                            information.contentLength = totalLength ?? 0
                            information.isByteRangeAccessSupported = true
                        }
                        dataRequest?.respond(with: chunk)
                        return true
                    }
                    if !accepted { break }
                    offset += Int64(chunk.count)
                    // Fewer bytes than requested means end of media.
                    if Int64(chunk.count) < chunkSize { break }
                }
                self.loaderQueue.async {
                    self.active.removeValue(forKey: requestID)
                    if !loadingRequest.isCancelled { loadingRequest.finishLoading() }
                }
            } catch {
                self.loaderQueue.async {
                    self.active.removeValue(forKey: requestID)
                    if !loadingRequest.isCancelled {
                        loadingRequest.finishLoading(with: error)
                    }
                }
            }
        }
        return true
    }

    func resourceLoader(_ resourceLoader: AVAssetResourceLoader,
                        didCancel loadingRequest: AVAssetResourceLoadingRequest) {
        active.removeValue(forKey: ObjectIdentifier(loadingRequest))?.cancel()
    }

    func cancel() {
        loaderQueue.sync {
            for task in active.values { task.cancel() }
            active.removeAll()
        }

    }

    deinit {

    }
}
