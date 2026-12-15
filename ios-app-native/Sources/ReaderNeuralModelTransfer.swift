import Foundation
#if canImport(FoundationNetworking)
import FoundationNetworking
#endif

// Automatic redirects are disabled; only explicit pinned hops are allowed.
// No credentials, cookies or cached response reuse.
private final class ReaderNeuralModelNoRedirect: NSObject, URLSessionTaskDelegate, @unchecked Sendable {
    func urlSession(_ session: URLSession, task: URLSessionTask,
                    willPerformHTTPRedirection response: HTTPURLResponse,
                    newRequest request: URLRequest,
                    completionHandler: @escaping @Sendable (URLRequest?) -> Void) {
        completionHandler(nil)
    }
}

// One artifact in an exclusively owned private stage. The manifest pin must
// already be approved by a separate gate. Complete is not hash verification.
enum ReaderNeuralModelTransfer {
    enum Result {
        case complete
        case interrupted(ReaderNeuralTransferPolicy.Resume?)
        case restartRequired
    }
    static func transfer(source: String, artifact: ReaderNeuralModelVerifier.Artifact,
                         stage: URL, resume: ReaderNeuralTransferPolicy.Resume?,
                         shouldPause: () -> Bool, progress: (Int64, Int64) -> Void) async -> Result {
        await transferWith(source:source,artifact:artifact,stage:stage,resume:resume,
                           shouldPause:shouldPause,progress:progress,protocolClasses:nil)
    }
    // Test injection keeps the production configuration and validates the same
    // response and file-writing code without contacting a remote server.
    static func transferWith(source:String,artifact:ReaderNeuralModelVerifier.Artifact,
        stage:URL,resume:ReaderNeuralTransferPolicy.Resume?,shouldPause:()->Bool,
        progress:(Int64,Int64)->Void,protocolClasses:[AnyClass]?) async -> Result {
        let fm = FileManager.default
        guard ReaderNeuralTransferPolicy.validSource(source), let url = URL(string: source),
              ReaderNeuralModelVerifier.requiredBytes([artifact]) != nil,
              let root = try? stage.resourceValues(forKeys: [.isDirectoryKey, .isSymbolicLinkKey]),
              root.isDirectory == true, root.isSymbolicLink == false else { return .restartRequired }
        let member = ReaderNeuralMagpieRange.member(source:source,name:artifact.name,bytes:artifact.bytes,sha:artifact.sha256)
        guard source != ReaderNeuralMagpieRange.source || member != nil else { return .restartRequired }
        let file = stage.appendingPathComponent(artifact.name)
        let offset = resume?.offset ?? 0
        if let resume {
            guard offset > 0, offset < artifact.bytes, ReaderNeuralTransferPolicy.strongETag(resume.etag) != nil,
                  let values = try? file.resourceValues(forKeys: [.isRegularFileKey,.isSymbolicLinkKey,.fileSizeKey]),
                  values.isRegularFile == true, values.isSymbolicLink == false,
                  values.fileSize.map({ Int64($0) }) == offset else { return .restartRequired }
        } else {
            guard !fm.fileExists(atPath: file.path),
                  (try? fm.destinationOfSymbolicLink(atPath: file.path)) == nil else { return .restartRequired }
        }
        if shouldPause() || Task.isCancelled { return .interrupted(resume) }
        let config = URLSessionConfiguration.ephemeral
        config.httpShouldSetCookies = false
        config.httpCookieStorage = nil
        config.urlCredentialStorage = nil
        config.urlCache = nil
        config.requestCachePolicy = .reloadIgnoringLocalCacheData
        config.timeoutIntervalForRequest = 15
        if let protocolClasses {config.protocolClasses=protocolClasses}
        let session = URLSession(configuration: config, delegate: ReaderNeuralModelNoRedirect(), delegateQueue: nil)
        defer { session.invalidateAndCancel() }
        func makeRequest(_ url: URL) -> URLRequest {
            var request = URLRequest(url:url)
            request.setValue("identity",forHTTPHeaderField:"Accept-Encoding")
            if let member {
                request.setValue("bytes=\(member.start + offset)-\(member.end)",forHTTPHeaderField:"Range")
            } else if resume != nil {
                request.setValue("bytes=\(offset)-",forHTTPHeaderField:"Range")
            }
            if let resume { request.setValue(resume.etag,forHTTPHeaderField:"If-Range") }
            return request
        }
        var request = makeRequest(url)
        var output: FileHandle?
        defer { try? output?.close() }
        var count = offset
        var tag = resume?.etag
        func interrupted() -> Result {
            do { try output?.synchronize() } catch { return .restartRequired }
            guard let tag, count > 0, count < artifact.bytes else { return .interrupted(nil) }
            return .interrupted(.init(offset: count, etag: tag))
        }
        do {
            var current = source
            var visited: Set<String> = [source]
            var hops = 0
            let bytes: URLSession.AsyncBytes
            let response: HTTPURLResponse
            while true {
                if shouldPause() || Task.isCancelled { return interrupted() }
                let (stream, rawResponse) = try await session.bytes(for: request)
                guard let http = rawResponse as? HTTPURLResponse,
                      http.url == request.url else { return .restartRequired }
                if !(300...399).contains(http.statusCode) {
                    bytes = stream
                    response = http
                    break
                }
                // Do not drain an untrusted redirect body. The next request is
                // rebuilt from scratch, forwarding only Range and If-Range.
                stream.task.cancel()
                guard let next = ReaderNeuralPinnedRedirectPolicy.next(source:source,current:current,
                    location:http.value(forHTTPHeaderField:"Location"),status:http.statusCode,hops:hops),
                    visited.insert(next).inserted,let nextURL=URL(string:next) else { return .restartRequired }
                current=next
                hops += 1
                request=makeRequest(nextURL)
            }
            let rawLength = response.value(forHTTPHeaderField: "Content-Length")
            let length = rawLength.flatMap(Int64.init)
            if rawLength != nil && length == nil { return .restartRequired }
            let range = response.value(forHTTPHeaderField:"Content-Range")
            let etag = response.value(forHTTPHeaderField:"ETag")
            let encoding = response.value(forHTTPHeaderField:"Content-Encoding")
            let candidate: ReaderNeuralTransferPolicy.Accepted?
            if let member {
                candidate = ReaderNeuralMagpieRange.accept(member:member,resume:resume,status:response.statusCode,
                    length:length,range:range,etag:etag,encoding:encoding)
            } else {
                candidate = ReaderNeuralTransferPolicy.accept(total:artifact.bytes,resume:resume,
                    status:response.statusCode,length:length,range:range,etag:etag,encoding:encoding)
            }
            guard let accepted = candidate else { return .restartRequired }
            tag = accepted.strongETag
            if resume == nil {
                guard fm.createFile(atPath: file.path, contents: nil) else { return .restartRequired }
            }
            let writer = try FileHandle(forWritingTo: file)
            output = writer
            guard try writer.seekToEnd() == UInt64(offset) else { return .restartRequired }
            var buffer = Data()
            buffer.reserveCapacity(64 * 1024)
            progress(count, artifact.bytes)
            for try await byte in bytes {
                if shouldPause() || Task.isCancelled { return interrupted() }
                guard Int64(buffer.count) < artifact.bytes - count else { return .restartRequired }
                buffer.append(byte)
                if buffer.count == 64 * 1024 {
                    try writer.write(contentsOf: buffer)
                    count += Int64(buffer.count)
                    buffer.removeAll(keepingCapacity: true)
                    progress(count, artifact.bytes)
                }
            }
            if !buffer.isEmpty {
                try writer.write(contentsOf: buffer)
                count += Int64(buffer.count)
                progress(count, artifact.bytes)
            }
            guard count == artifact.bytes else { return interrupted() }
            try writer.synchronize()
            return .complete
        } catch { return interrupted() }
    }
}
