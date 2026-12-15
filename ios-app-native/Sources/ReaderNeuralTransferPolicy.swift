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

// Fixed NVIDIA archive member mapping, verified in run 49625087771.
 // No arbitrary archive paths, ranges, or substitutions may be requested.
enum ReaderNeuralMagpieRange {
    static let source = "https://huggingface.co/nvidia/magpie_tts_multilingual_357m/resolve/19806879b16d3f2ccf28fb112b1bcd16a3c7923e/magpie_tts_multilingual_357m.nemo"
    static let archiveBytes: Int64 = 1470208000
    struct Member {
        let start: Int64
        let end: Int64
        let sha: String
        var bytes: Int64 { end - start + 1 }
    }
    private static let members: [String: Member] = [
        "05adc40366e149b69319acd4b28a4919_pt_br_prondict-v1.0.dict": .init(start: 3072, end: 3583355, sha: "6492abc404db16bbad83dd9d7f9a60eb617699f0a3ff54b3be6184e14507b745"),
        "41913ebaa70342058574da74293b7630_magpie_tts_multilingual_357m.nemo.speakers.json": .init(start: 10907136, end: 10907203, sha: "36cdcf01ebc0afb506660ac71f2d0a211236374ad5c872d7d8d985a3f9f6ccaf"),
        "61d57a4ccb064d1e8e3d9f871c571932_heteronyms-052722": .init(start: 10909184, end: 10910789, sha: "b701909aedf753172eff223950f8859cd4b9b4c80199cf0a6e9ac4a307c8f8ec"),
        "74b3e832fe914a569fcd42b51d06b2f1_ipa_dict_nv23.05.txt": .init(start: 10912768, end: 10918186, sha: "252e8eaf60dfd891520759913dc8534393eebfa8d57192365f76f9229f294e9e"),
        "7dbc31751f224f2486090d59dc95b9f7_es_ES_nv230301.dict": .init(start: 10919936, end: 13150845, sha: "94c9a25bb359f733cd863c887d0112e7ae19a744b0333ef64b6a88e576428669"),
        "c5e4ec2af5a14ce294f4b9edcc936535_de_nv230119.heteronym": .init(start: 13152768, end: 13197333, sha: "771cc585a574fd35bd14f4ce6108edf1e0e512a8dbc810db7de4c1165ba9d0ef"),
        "cf01ab5c48c84f3282ef7888263361e5_de_nv230119.dict": .init(start: 13199360, end: 17513266, sha: "5c7bbf3346ebd6dc57769b5cc805124215cb1bcc3b8174c4254e9e928c5d6094"),
        "dc7d60d6b15a4651b21c9ca2932b62c6_ipa_cmudict-0.7b_nv23.01.txt": .init(start: 1459781120, end: 1462874216, sha: "7ea5c4c2c59cc780748b24d4ab60bd689779c4ac4ea7e27c0a8c3e20f300c0fa"),
        "339da71c54b046f98cbcf38ef6d4ff67_hindi_phoneme_merged_phoneme_dict.dict": .init(start: 1462876160, end: 1470196023, sha: "3b50cc2c21cd8d34983d8492c91308e9db4a58c1194d6506fdbb2b97aead75fc"),
        "model_config.yaml": .init(start: 1470197760, end: 1470206117, sha: "9577bfa4769981849feccd6a54d38425d81fff41ac16c282f60be97faf46ebe4")
    ]
    static func member(source: String, name: String, bytes: Int64, sha: String) -> Member? {
        guard source == Self.source, let m = members[name], m.bytes == bytes, m.sha == sha else { return nil }
        return m
    }
    static func accept(member: Member, resume: ReaderNeuralTransferPolicy.Resume?, status: Int,
                       length: Int64?, range: String?, etag: String?, encoding: String?) -> ReaderNeuralTransferPolicy.Accepted? {
        let offset = resume?.offset ?? 0
        guard member.start >= 0, member.end >= member.start, member.end < archiveBytes,
              offset >= 0, offset < member.bytes, status == 206,
              encoding == nil || encoding?.lowercased() == "identity",
              range == "bytes \(member.start + offset)-\(member.end)/\(archiveBytes)",
              length == nil || length == member.bytes - offset else { return nil }
        let tag = ReaderNeuralTransferPolicy.strongETag(etag)
        if let resume {
            guard offset > 0, let tag, tag == resume.etag else { return nil }
        }
        return .init(remaining: member.bytes - offset, strongETag: tag)
    }
}
