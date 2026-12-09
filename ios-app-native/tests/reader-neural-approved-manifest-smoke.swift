import Foundation
#if canImport(CryptoKit)
import CryptoKit
#endif
@main struct ReaderNeuralApprovedManifestSmoke {
    static func main() {
        typealias M=ReaderNeuralApprovedManifest
        let h=String(repeating:"a",count:64),e=String(repeating:"b",count:64)
        let f=M.DataFile(source:"https://example.invalid/v1/model.onnx",artifact:.init(name:"model.onnx",bytes:3,sha256:h),license:"Apache-2.0",licenseEvidence:e)
        let p=M.Package(files:[f])
        precondition(M.production().voices.isEmpty)
        #if canImport(CryptoKit)
        let expected=SHA256.hash(data:Data("tiflo-neural-package-v1\nmodel.onnx\t3\taaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa\thttps://example.invalid/v1/model.onnx\tApache-2.0\tbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb\n".utf8)).map{String(format:"%02x",$0)}.joined()
        precondition(M.packageID(p)==expected)
        let a=M.Approval(voice:"kokoro:a",packages:[p],runtimeEvidence:e,readingEvidence:e,distributionEvidence:e,offline:true,noAdditionalCost:true)
        let b=M.Approval(voice:"kokoro:b",packages:[p],runtimeEvidence:e,readingEvidence:e,distributionEvidence:e,offline:true,noAdditionalCost:true)
        let result=M.compile([a,b])!
        precondition(result.voices["kokoro:a"] == [expected] && result.packages.count==1)
        precondition(M.compile([a,a]) == nil)
        precondition(M.compile([.init(voice:"kokoro:c",packages:[p],runtimeEvidence:e,readingEvidence:"",distributionEvidence:e,offline:true,noAdditionalCost:true)]) == nil)
        #else
        precondition(M.packageID(p)==nil)
        #endif
        print("Reader neural approval manifest smoke passed")
    }
}
