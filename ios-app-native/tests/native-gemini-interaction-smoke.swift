import Foundation
@main struct NativeGeminiInteractionSmoke {
    static func main() throws {
        let p=NativeGeminiInteraction.payload(text:"Hola, mañana.",voice:"Kore")
        precondition(p["store"] as? Bool == false)
        let input=p["input"] as! [[String:Any]]
        precondition((input[0]["content"] as! [[String:Any]])[0]["text"] as? String == "Hola, mañana.")
        let root:[String:Any]=["status":"completed","steps":[["type":"model_output","content":[["type":"audio","mime_type":"audio/wav","data":"YWJj"]]]]]
        let encoded=try NativeGeminiInteraction.encodedAudio(root)
        precondition(encoded=="YWJj")
        precondition((try? NativeGeminiInteraction.encodedAudio(["status":"failed"])) == nil)
        precondition(NativeGeminiInteraction.status(403) == .refused && NativeGeminiInteraction.status(429) == .quota && NativeGeminiInteraction.status(404) == .modelUnavailable)
        precondition(!NativeGeminiInteraction.validWav(Data("RIFF".utf8)))
        let wave=Data([82,73,70,70,38,0,0,0,87,65,86,69,102,109,116,32,16,0,0,0,1,0,1,0,192,93,0,0,128,187,0,0,2,0,16,0,100,97,116,97,2,0,0,0,1,0])
        precondition(NativeGeminiInteraction.validWav(wave))
        precondition(!NativeGeminiInteraction.validWav(Data(wave.dropLast())))
        print("Gemini Interactions contract passed")
    }
}
