import Foundation
import SherpaOnnx

// Candidate source set only; do not link in release until licenses and
// device tests pass. Own one frontend and one synthesizer per reader lease.
final class ReaderNeuralKokoroEngine: ReaderNeuralSpanishAdapter.Engine {
    private var frontend:ReaderNeuralLocalG2P?
    private var engine:SherpaOnnxOfflineTtsWrapper?
    private var allowed=Set<Unicode.Scalar>()
    private let regex=try! NSRegularExpression(pattern:"[\\p{L}\\p{M}]+|[.,!?;:]|\\s+")
    private final class Cancellation {
        let check:()->Bool
        init(_ check:@escaping ()->Bool){self.check=check}
    }
    private enum Failure:Error {case unavailable,unsupported,cancelled,invalidAudio}
    static func open(_ files:ReaderNeuralSpanishAdapter.ModelFiles)->ReaderNeuralSpanishAdapter.Open {
        let handle=ReaderNeuralKokoroEngine()
        do {
            try handle.initialize(files)
            return .ready(handle)
        } catch {
            // ARC releases both wrappers before returning the clean failure.
            handle.frontend=nil;handle.engine=nil
            return .cleanFailure(error)
        }
    }
    private func initialize(_ files:ReaderNeuralSpanishAdapter.ModelFiles)throws {
        let lines=try String(contentsOf:files.tokens,encoding:.utf8)
        for line in lines.split(separator:"\n") {
            if let delimiter=line.lastIndex(of:" ") {
                let token=String(line[..<delimiter])
                if token=="<space>" || token.isEmpty {allowed.insert(" ")}
                else if token.unicodeScalars.count==1 {allowed.insert(token.unicodeScalars.first!)}
            }
        }
        let kokoro=sherpaOnnxOfflineTtsKokoroModelConfig(model:files.model.path,voices:files.voices.path,tokens:files.tokens.path,lexicon:"")
        let model=sherpaOnnxOfflineTtsModelConfig(kokoro:kokoro,debug:0)
        var config=sherpaOnnxOfflineTtsConfig(model:model)
        let tts=SherpaOnnxOfflineTtsWrapper(config:&config)
        guard tts.tts != nil else{throw Failure.unavailable}
        engine=tts
        frontend=try ReaderNeuralLocalG2P(root:files.encoder.deletingLastPathComponent())
    }
    func render(_ text:String,sid:Int,cancelled:()->Bool)throws->[Float] {
        guard !cancelled() else{throw Failure.cancelled}
        guard let frontend,let engine else{throw Failure.unavailable}
        let language: String
        #if TIFLO_KOKORO_INTERNATIONAL_DIAGNOSTIC
        guard let diagnosticLanguage = ReaderNeuralKokoroInventory.diagnosticLanguage(sid: sid) else { throw Failure.unavailable }
        language = diagnosticLanguage
        #else
        guard [28,29,53].contains(sid) else { throw Failure.unavailable }
        language = "es"
        #endif
        let prepared: String
        if language == "es" {
            prepared = try ReaderNeuralSpanishText.prepare(text)
        } else {
            // Fail closed on numbers and unknown punctuation until the
            // language-specific normalizers are independently validated.
            guard (1...120).contains(text.utf16.count) else { throw Failure.unsupported }
            prepared = text.precomposedStringWithCanonicalMapping
                .replacingOccurrences(of: "’", with: "'")
                .trimmingCharacters(in: .whitespacesAndNewlines)
            guard !prepared.isEmpty else { throw Failure.unsupported }
        }
        let ns=prepared as NSString
        var position=0,ipa=""
        #if TIFLO_KOKORO_EXTENDED_DIAGNOSTIC
        if let result = try ReaderNeuralKokoroExtendedFrontend.phonemes(prepared, language: language, cancelled: cancelled) {
            ipa = result
            position = ns.length
        }
        #endif
        if position == 0 {
        for match in regex.matches(in:prepared,range:NSRange(location:0,length:ns.length)) {
            guard !cancelled() else{throw Failure.cancelled}
            guard match.range.location==position else{throw Failure.unsupported}
            position=NSMaxRange(match.range)
            let part=ns.substring(with:match.range)
            if part.rangeOfCharacter(from:.letters) != nil {ipa += try frontend.phonemes(for:part, language:language)}
            else if part.trimmingCharacters(in:.whitespacesAndNewlines).isEmpty {ipa += " "}
            else {ipa += part}
        }
        }
        guard position==ns.length,!ipa.isEmpty,ipa.unicodeScalars.allSatisfy({allowed.contains($0)}) else{throw Failure.unsupported}
        var gen=SherpaOnnxGenerationConfigSwift()
        gen.sid=sid
        gen.phonemeCodepoints=[ipa.unicodeScalars.map{Int32($0.value)}]
        let audio=withoutActuallyEscaping(cancelled){check in
            let box=Cancellation(check)
            let raw=Unmanaged.passUnretained(box).toOpaque()
            return withExtendedLifetime(box){
                engine.generateWithConfig(text:prepared,config:gen,callback:{_,_,_,arg in
                    guard let arg else{return 0}
                    return Unmanaged<Cancellation>.fromOpaque(arg).takeUnretainedValue().check() ? 0 : 1
                },arg:raw)
            }
        }
        guard !cancelled() else{throw Failure.cancelled}
        guard audio.sampleRate==24000,(1...720000).contains(Int(audio.n)) else{throw Failure.invalidAudio}
        return audio.samples
    }
    func close()throws {frontend=nil;engine=nil}
}
