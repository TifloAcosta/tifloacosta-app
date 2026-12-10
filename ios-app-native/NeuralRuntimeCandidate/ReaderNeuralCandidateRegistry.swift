import Foundation

// Only compiled candidate build can link this provider. Approval remains
// independent and must match all six immutable artifact identities.
enum ReaderNeuralCandidateRegistry {
    private struct Pin:Equatable {let bytes:Int64;let sha:String;let source:String}
    private static let exact:[String:Pin]=[
        "model_int8.onnx":Pin(bytes:114202993,sha:"75635ea3b85a32d00094dcdd61a258aba87c160f7c264c304a7b3ae9d734195e",source:"https://huggingface.co/csukuangfj/kokoro-int8-multi-lang-v1_0/resolve/57adb37fc0e8d4bd430cfc1b8f8c2294945b9af2/model.int8.onnx"),
        "voices.bin":Pin(bytes:28200960,sha:"1c5a5b983d3d50d8586d437a51f3faa2da7919ce76a013c081e65671a3447c29",source:"https://huggingface.co/csukuangfj/kokoro-int8-multi-lang-v1_0/resolve/57adb37fc0e8d4bd430cfc1b8f8c2294945b9af2/voices.bin"),
        "tokens.txt":Pin(bytes:687,sha:"6ebb6bb288f20f3ae8d004d3c2ca27697da27c037d75e81a60e2a6a663f95425",source:"https://huggingface.co/csukuangfj/kokoro-int8-multi-lang-v1_0/resolve/57adb37fc0e8d4bd430cfc1b8f8c2294945b9af2/tokens.txt"),
        "g2p_encoder_int8.onnx":Pin(bytes:7442863,sha:"096c71ce8373bd6d4c364b9fb2b20d8bad069fe3377e8753bd0fe15547d4be7d",source:"https://huggingface.co/northlight-ai/gpl-free-multilingual-g2p-onnx/resolve/2df88f5dbfbafc2dc6f23ea126a779578096bcea/onnx/g2p_encoder_int8.onnx"),
        "g2p_decoder_int8.onnx":Pin(bytes:8760593,sha:"c49ed6acd4df71eb97cd9c85c91bdb9eb8b2dfbc603c3ce76773e8177b089b1f",source:"https://huggingface.co/northlight-ai/gpl-free-multilingual-g2p-onnx/resolve/2df88f5dbfbafc2dc6f23ea126a779578096bcea/onnx/g2p_decoder_int8.onnx"),
        "g2p_tokenizer.json":Pin(bytes:56791,sha:"c91cf2b63537edbcd03a45bb27dc5be86ca8f870b972870e791655d9d947f124",source:"https://huggingface.co/northlight-ai/gpl-free-multilingual-g2p-onnx/resolve/2df88f5dbfbafc2dc6f23ea126a779578096bcea/g2p_tokenizer.json")]
    static func adapters()->[ReaderNeuralNativeRuntimeOwner.Adapter] {
        let manifest=ReaderNeuralApprovedManifest.production()
        let matches=manifest.packages.filter{id,pins in
            pins.count==exact.count && Set(pins.map{$0.artifact.name})==Set(exact.keys) &&
            pins.allSatisfy{p in p.version==id && exact[p.artifact.name]==Pin(bytes:p.artifact.bytes,sha:p.artifact.sha256,source:p.source)}
        }
        guard matches.count==1,let id=matches.keys.first else{return []}
        return ReaderNeuralSpanishAdapter.adapters(approved:manifest.voices.mapValues{Set($0)},packageID:id,
            compatible:{true},open:ReaderNeuralKokoroEngine.open)
    }
}
