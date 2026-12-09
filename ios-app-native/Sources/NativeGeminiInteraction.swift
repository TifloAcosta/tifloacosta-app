import Foundation

// Gemini 3.8 single-speaker Interactions API, stateless, no automatic retry.
enum NativeGeminiInteraction {
    static let model = "gemini-3.8-flash-tts"
    static let endpoint = "https://generativelanguage.googleapis.com/v1beta/interactions"
    static let maxResponseBytes = 16 * 1024 * 1024
    enum Failure: String, Swift.Error {
        case badRequest, refused, modelUnavailable, quota, timeout, network, service, invalidAudio
    }
    static func status(_ code:Int)->Failure? {
        switch code {
        case 200..<300:return nil
        case 400:return .badRequest
        case 401,403:return .refused
        case 404,410:return .modelUnavailable
        case 408,504:return .timeout
        case 429:return .quota
        default:return .service
        }
    }
    static func payload(text:String,voice:String)->[String:Any] {
        ["model":model,"store":false,"stream":false,
         "input":[["type":"user_input","content":[["type":"text","text":text]]]],
         "response_format":["type":"audio","mime_type":"audio/wav","sample_rate":24000],
         "generation_config":["speech_config":[["voice":voice]]]]
    }
    static func encodedAudio(_ root:[String:Any]) throws -> String {
        guard root["status"] as? String == "completed",let steps=root["steps"] as? [[String:Any]] else{throw Failure.invalidAudio}
        var encoded:String?
        for step in steps where step["type"] as? String == "model_output" {
            for item in (step["content"] as? [[String:Any]] ?? []) where item["type"] as? String == "audio" {
                guard encoded == nil,(item["mime_type"] as? String ?? "audio/wav").lowercased()=="audio/wav",
                      let data=item["data"] as? String,!data.isEmpty else{throw Failure.invalidAudio}
                encoded=data
            }
        }
        guard let encoded else{throw Failure.invalidAudio}
        return encoded
    }
    static func validWav(_ bytes:Data)->Bool {
        func tag(_ p:Int,_ t:String)->Bool {p>=0 && p<=bytes.count-4 && bytes[p..<(p+4)].elementsEqual(t.utf8)}
        func u16(_ p:Int)->Int {Int(bytes[p]) | (Int(bytes[p+1])<<8)}
        func u32(_ p:Int)->Int {(0..<4).reduce(0){$0 | (Int(bytes[p+$1]) << (8*$1))}}
        guard bytes.count>=44,tag(0,"RIFF"),tag(8,"WAVE"),u32(4)==bytes.count-8 else{return false}
        var p=12,fmt=false,audio=false
        while p<=bytes.count-8 {
            let size=u32(p+4),start=p+8
            guard size<=bytes.count-start else{return false}
            if tag(p,"fmt ") {
                guard !fmt,size>=16,u16(start)==1,u16(start+2)==1,u32(start+4)==24000,
                      u32(start+8)==48000,u16(start+12)==2,u16(start+14)==16 else{return false}
                fmt=true
            } else if tag(p,"data") {
                guard !audio,size>0,size%2==0 else{return false}
                audio=true
            }
            let next=start+size+size%2
            guard next<=bytes.count else{return false}
            p=next
        }
        return fmt && audio && p==bytes.count
    }
}
