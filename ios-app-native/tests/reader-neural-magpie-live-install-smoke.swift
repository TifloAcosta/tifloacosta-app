import Foundation
@main struct MagpieLiveInstall {
    static func main() async throws {
        let root=FileManager.default.temporaryDirectory.appendingPathComponent("magpie-"+UUID().uuidString,isDirectory:true)
        try FileManager.default.createDirectory(at:root,withIntermediateDirectories:false)
        defer { try? FileManager.default.removeItem(at:root) }
        let source=ReaderNeuralMagpieRange.source
        let id=String(repeating:"d",count:64)
        let artifacts:[ReaderNeuralModelVerifier.Artifact]=[
            .init(name:"05adc40366e149b69319acd4b28a4919_pt_br_prondict-v1.0.dict",bytes:3580284,sha256:"6492abc404db16bbad83dd9d7f9a60eb617699f0a3ff54b3be6184e14507b745"),
            .init(name:"41913ebaa70342058574da74293b7630_magpie_tts_multilingual_357m.nemo.speakers.json",bytes:68,sha256:"36cdcf01ebc0afb506660ac71f2d0a211236374ad5c872d7d8d985a3f9f6ccaf"),
            .init(name:"61d57a4ccb064d1e8e3d9f871c571932_heteronyms-052722",bytes:1606,sha256:"b701909aedf753172eff223950f8859cd4b9b4c80199cf0a6e9ac4a307c8f8ec"),
            .init(name:"74b3e832fe914a569fcd42b51d06b2f1_ipa_dict_nv23.05.txt",bytes:5419,sha256:"252e8eaf60dfd891520759913dc8534393eebfa8d57192365f76f9229f294e9e"),
            .init(name:"7dbc31751f224f2486090d59dc95b9f7_es_ES_nv230301.dict",bytes:2230910,sha256:"94c9a25bb359f733cd863c887d0112e7ae19a744b0333ef64b6a88e576428669"),
            .init(name:"c5e4ec2af5a14ce294f4b9edcc936535_de_nv230119.heteronym",bytes:44566,sha256:"771cc585a574fd35bd14f4ce6108edf1e0e512a8dbc810db7de4c1165ba9d0ef"),
            .init(name:"cf01ab5c48c84f3282ef7888263361e5_de_nv230119.dict",bytes:4313907,sha256:"5c7bbf3346ebd6dc57769b5cc805124215cb1bcc3b8174c4254e9e928c5d6094"),
            .init(name:"dc7d60d6b15a4651b21c9ca2932b62c6_ipa_cmudict-0.7b_nv23.01.txt",bytes:3093097,sha256:"7ea5c4c2c59cc780748b24d4ab60bd689779c4ac4ea7e27c0a8c3e20f300c0fa"),
            .init(name:"339da71c54b046f98cbcf38ef6d4ff67_hindi_phoneme_merged_phoneme_dict.dict",bytes:7319864,sha256:"3b50cc2c21cd8d34983d8492c91308e9db4a58c1194d6506fdbb2b97aead75fc"),
            .init(name:"model_config.yaml",bytes:8358,sha256:"9577bfa4769981849feccd6a54d38425d81fff41ac16c282f60be97faf46ebe4")
        ]
        let total=ReaderNeuralModelVerifier.requiredBytes(artifacts)!
        precondition(total==20598079)
        let pins=artifacts.map{ReaderNeuralCheckpoint.Pin(version:id,source:source,artifact:$0)}
        var calls=0
        let coordinator=ReaderNeuralInstallCoordinator.fixture(root:root,pins:pins) {pin,dir,resume,stop,progress in
            calls+=1
            print("Transfer",pin.artifact.name,"resume",resume?.offset ?? 0)
            let result=await ReaderNeuralModelTransfer.transfer(source:pin.source,artifact:pin.artifact,stage:dir,resume:resume,shouldPause:stop,progress:progress)
            switch result {
            case .complete: print("Received",pin.artifact.name)
            case .interrupted(let checkpoint): print("Interrupted",checkpoint?.offset ?? -1)
            case .restartRequired: print("Response refused",pin.artifact.name)
            }
            return result
        }
        var pause=false
        let first=await coordinator.run(version:id,stop:{pause ? .pause : .proceed},progress:{n,_ in if n>=65536 {pause=true}})
        guard first == .paused else{fatalError("Expected persisted pause; result: \(first)")}
        pause=false
        let second=await coordinator.run(version:id,stop:{.proceed},progress:{_,_ in})
        guard second == .installed else{fatalError("Expected complete verified installation; result: \(second)")}
        let directory=root.appendingPathComponent("model-"+id)
        precondition(ReaderNeuralModelVerifier.verify(directory,artifacts:artifacts))
        let previous=calls
        let third=await coordinator.run(version:id,stop:{.proceed},progress:{_,_ in})
        precondition(third == .alreadyInstalled && previous==calls)
        print("PASS: live original ten-file package, paused/resumed, verified exact SHA256, atomic commit, no duplicate downloads; 20598079 bytes")
    }
}
