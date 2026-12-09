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
        print("Gemini Interactions contract passed")
    }
}
