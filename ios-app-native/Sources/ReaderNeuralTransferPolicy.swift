import Foundation

// Pure HTTP response policy. No I/O or authorization. The URL must originate
// from a separately approved bundled manifest, never the research catalog.
enum ReaderNeuralTransferPolicy {
    struct Resume { let offset: Int64; let etag: String }
    struct Accepted { let remaining: Int64; let strongETag: String? }
    static func strongETag(_ value: String?) -> String? {
        guard let value,
              value.range(of: #"\A"[!#-~]+"\z"#, options: .regularExpression) != nil
        else { return nil }
        return value
    }
    static func validSource(_ source: String) -> Bool {
        guard let u = URLComponents(string: source), u.scheme == "https",
              let host = u.host, !host.isEmpty,
              u.user == nil, u.password == nil, u.port == nil,
              u.query == nil, u.fragment == nil,
              u.percentEncodedPath.range(of: #"\A/(?:[A-Za-z0-9_-]+(?:\.[A-Za-z0-9_-]+)*/)*[A-Za-z0-9_-]+(?:\.[A-Za-z0-9_-]+)*\z"#, options: .regularExpression) != nil,
              !u.percentEncodedPath.contains("//") else { return false }
        return true
    }
    static func accept(total: Int64, resume: Resume?, status: Int, length: Int64?,
                       range: String?, etag: String?, encoding: String?) -> Accepted? {
        guard total > 0, encoding == nil || encoding?.lowercased() == "identity" else { return nil }
        let tag = strongETag(etag)
        guard let resume else {
            guard status == 200, range == nil, length == nil || length == total else { return nil }
            return Accepted(remaining: total, strongETag: tag)
        }
        guard resume.offset > 0, resume.offset < total, strongETag(resume.etag) != nil,
              tag == resume.etag, status == 206 else { return nil }
        let remaining = total - resume.offset
        guard range == "bytes \(resume.offset)-\(total - 1)/\(total)",
              length == nil || length == remaining else { return nil }
        return Accepted(remaining: remaining, strongETag: tag)
    }
}
