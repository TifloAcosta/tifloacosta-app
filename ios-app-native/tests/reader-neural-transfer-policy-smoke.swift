import Foundation

@main
struct ReaderNeuralTransferPolicySmoke {
    static func main() {
        typealias P = ReaderNeuralTransferPolicy
        precondition(P.validSource("https://example.invalid/v1/model.onnx"))
        for u in ["http://example.invalid/v1/model.onnx", "https://user@example.invalid/v1/model.onnx",
            "https://example.invalid:443/v1/model.onnx", "https://example.invalid/v1/model.onnx?x=1",
            "https://example.invalid/v1/../model.onnx", "https://example.invalid/v1/%2e%2e/model.onnx",
            "https://example.invalid/v1//model.onnx", "https://example.invalid/"] {
            precondition(!P.validSource(u))
        }
        precondition(P.validSource("https://huggingface.co/nvidia/nemo-nano-codec-22khz_1.89kbps/resolve/abc/model.f16.gguf"))
        for path in ["/v1/./model.onnx","/v1/../model.onnx","/v1/%2e%2e/model.onnx","/v1/model..onnx","/v1/.hidden","/v1/model.onnx/"] {
            precondition(!P.validSource("https://example.invalid"+path),path)
        }
        let tag = "\"v1\""
        let r = P.Resume(offset: 40, etag: tag)
        func a(_ status: Int, _ length: Int64?, _ range: String?, _ etag: String?, _ encoding: String? = nil,
               resume: P.Resume? = nil) -> P.Accepted? {
            P.accept(total: 100, resume: resume, status: status, length: length,
                     range: range, etag: etag, encoding: encoding)
        }
        precondition(a(200,100,nil,tag)?.remaining == 100)
        precondition(a(302,100,nil,tag) == nil)
        precondition(a(200,99,nil,tag) == nil)
        precondition(a(200,100,nil,tag,"gzip") == nil)
        precondition(a(206,100,"bytes 0-99/100",tag) == nil)
        precondition(a(200,100,nil,"W/\"v1\"")?.strongETag == nil)
        precondition(a(206,60,"bytes 40-99/100",tag,"identity",resume:r)?.remaining == 60)
        precondition(a(200,100,nil,tag,resume:r) == nil)
        precondition(a(206,60,"bytes 40-99/100","\"v2\"",resume:r) == nil)
        precondition(a(206,60,"bytes 39-99/100",tag,resume:r) == nil)
        precondition(a(206,60,"bytes 40-99/101",tag,resume:r) == nil)
        precondition(a(206,61,"bytes 40-99/100",tag,resume:r) == nil)
        precondition(a(206,60,"bytes 40-99/100",nil,resume:r) == nil)
        precondition(a(206,0,"bytes 100-99/100",tag,resume:.init(offset:100,etag:tag)) == nil)
        print("Reader neural HTTP response policy passed")
    }
}
