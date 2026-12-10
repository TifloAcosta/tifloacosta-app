import Foundation
#if canImport(FoundationNetworking)
import FoundationNetworking
#endif

// All requests are intercepted in-process. No host is contacted.
final class NeuralFixtureProtocol: URLProtocol, @unchecked Sendable {
    override class func canInit(with request:URLRequest)->Bool {true}
    override class func canonicalRequest(for request:URLRequest)->URLRequest {request}
    override func startLoading() {
        guard let url=request.url else{client?.urlProtocol(self,didFailWithError:URLError(.badURL));return}
        let etag="\"immutable-v1\""
        var code=200,headers=["Content-Length":"65537","ETag":etag],body=Data(repeating:7,count:65537)
        if url.host=="huggingface.co" {
            code=302
            headers=["Location":"https://us.aws.cdn.hf.co/xorbs/default/fixture?signature=opaque","Content-Length":"0"]
            body=Data()
        } else if url.host=="us.aws.cdn.hf.co" {
            guard request.value(forHTTPHeaderField:"Authorization")==nil,
                  request.value(forHTTPHeaderField:"Cookie")==nil,
                  request.value(forHTTPHeaderField:"Range")=="bytes=65536-",
                  request.value(forHTTPHeaderField:"If-Range")==etag else {
                client?.urlProtocol(self,didFailWithError:URLError(.badServerResponse));return
            }
            code=206;headers=["Content-Length":"1","Content-Range":"bytes 65536-65536/65537","ETag":etag]
            body=Data([7])
        } else if url.lastPathComponent=="hostile.onnx" {
            code=302;headers=["Location":"https://evil.example/xorbs/default/a","Content-Length":"0"];body=Data()
        } else { switch url.lastPathComponent {
        case "compressed.onnx":headers["Content-Encoding"]="gzip"
        case "oversized.onnx":headers["Content-Length"]="65538"
        default:
            if let range=request.value(forHTTPHeaderField:"Range"){
                guard range=="bytes=65536-",request.value(forHTTPHeaderField:"If-Range")==etag else{
                    client?.urlProtocol(self,didFailWithError:URLError(.badServerResponse));return
                }
                code=206;headers=["Content-Length":"1","Content-Range":"bytes 65536-65536/65537","ETag":url.lastPathComponent=="changed.onnx" ? "\"changed\"" : etag]
                body=Data([7])
            }
        }
        }
        let response=HTTPURLResponse(url:url,statusCode:code,httpVersion:"HTTP/1.1",headerFields:headers)!
        client?.urlProtocol(self,didReceive:response,cacheStoragePolicy:.notAllowed)
        client?.urlProtocol(self,didLoad:body)
        client?.urlProtocolDidFinishLoading(self)
    }
    override func stopLoading(){}
}
@main struct ReaderNeuralTransferSmoke {
    static func main() async throws {
        let fm=FileManager.default
        let root=fm.temporaryDirectory.appendingPathComponent(UUID().uuidString,isDirectory:true)
        try fm.createDirectory(at:root,withIntermediateDirectories:false)
        defer{try? fm.removeItem(at:root)}
        let source="https://example.invalid/v1/model.onnx"
        let artifact=ReaderNeuralModelVerifier.Artifact(name:"model.onnx",bytes:65537,sha256:String(repeating:"a",count:64))
        let file=root.appendingPathComponent(artifact.name)
        var done:Int64=0
        let stop=await ReaderNeuralModelTransfer.transferWith(source:source,artifact:artifact,stage:root,resume:nil,shouldPause:{done==65536},progress:{n,_ in done=n},protocolClasses:[NeuralFixtureProtocol.self])
        guard case .interrupted(let resume?)=stop,resume.offset==65536,resume.etag=="\"immutable-v1\"" else{fatalError("partial transfer")}
        let partial=try Data(contentsOf:file)
        precondition(partial.count==65536)
        let bad=await ReaderNeuralModelTransfer.transferWith(source:"https://example.invalid/v1/changed.onnx",artifact:artifact,stage:root,resume:resume,shouldPause:{false},progress:{_,_ in},protocolClasses:[NeuralFixtureProtocol.self])
        guard case .restartRequired=bad else{fatalError("changed ETag accepted")}
        let unchanged=try Data(contentsOf:file)
        precondition(unchanged==partial)
        let good=await ReaderNeuralModelTransfer.transferWith(source:source,artifact:artifact,stage:root,resume:resume,shouldPause:{false},progress:{_,_ in},protocolClasses:[NeuralFixtureProtocol.self])
        guard case .complete=good else{fatalError("valid range rejected")}
        let full=try Data(contentsOf:file)
        precondition(full==Data(repeating:7,count:65537))
        precondition(!ReaderNeuralModelVerifier.verify(root,artifacts:[artifact]))
        try fm.removeItem(at:file)
        for name in ["compressed.onnx","oversized.onnx"] {
            let result=await ReaderNeuralModelTransfer.transferWith(source:"https://example.invalid/v1/"+name,artifact:artifact,stage:root,resume:nil,shouldPause:{false},progress:{_,_ in},protocolClasses:[NeuralFixtureProtocol.self])
            guard case .restartRequired=result else{fatalError("invalid response accepted")}
            precondition(!fm.fileExists(atPath:file.path))
        }
        let pinned="https://huggingface.co/csukuangfj/kokoro-int8-multi-lang-v1_0/resolve/57adb37fc0e8d4bd430cfc1b8f8c2294945b9af2/model.int8.onnx"
        try partial.write(to:file)
        let redirect=await ReaderNeuralModelTransfer.transferWith(source:pinned,artifact:artifact,stage:root,resume:resume,shouldPause:{false},progress:{_,_ in},protocolClasses:[NeuralFixtureProtocol.self])
        guard case .complete=redirect else{fatalError("Pinned resumed redirect rejected")}
        let redirected=try Data(contentsOf:file)
        precondition(redirected==full)
        try fm.removeItem(at:file)
        let hostile=await ReaderNeuralModelTransfer.transferWith(source:"https://example.invalid/v1/hostile.onnx",artifact:artifact,stage:root,resume:nil,shouldPause:{false},progress:{_,_ in},protocolClasses:[NeuralFixtureProtocol.self])
        guard case .restartRequired=hostile else{fatalError("Unreviewed redirect accepted")}
        precondition(!fm.fileExists(atPath:file.path))
        print("Neural transfer integration fixtures passed")
        if ProcessInfo.processInfo.environment["TIFLO_NEURAL_HTTPS_PROBE"] == "1" {
            // Explicit CI diagnostic only, never downloads models or user data.
            let live=ReaderNeuralModelVerifier.Artifact(name:"model.onnx",bytes:3,sha256:"ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad")
            var progress:Int64 = -1
            let result=await ReaderNeuralModelTransfer.transfer(source:"https://raw.githubusercontent.com/TifloAcosta/tifloacosta-app/624262416c94beb5e803abe32664107d10ce8162/android-native-prototype/test-fixtures/neural-https-probe.txt",artifact:live,stage:root,resume:nil,shouldPause:{false},progress:{n,_ in progress=n})
            guard case .complete=result else{fatalError("Pinned HTTPS diagnostic failed")}
            precondition(ReaderNeuralModelVerifier.verify(root,artifacts:[live]))
            precondition(progress==3)
            let data=try Data(contentsOf:root.appendingPathComponent(live.name))
            precondition(data==Data("abc".utf8))
            print("Pinned HTTPS diagnostic: verified 3 bytes, no model installed")
        }
    }
}
