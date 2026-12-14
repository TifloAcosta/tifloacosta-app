import Foundation

// Compiled candidate binding. No runtime is registered or approved by this
// file. Only a native provider bundled with the app can construct adapters.
enum ReaderNeuralSpanishAdapter {
    struct Variant {let voice:String;let sid:Int}
    static let variants=[
        Variant(voice:"kokoro:ef_dora",sid:28),
        Variant(voice:"kokoro:em_alex",sid:29),
        Variant(voice:"kokoro:em_santa",sid:53)]
    struct ModelFiles {
        let model:URL;let voices:URL;let tokens:URL
        let encoder:URL;let decoder:URL;let tokenizer:URL
    }
    protocol Engine:AnyObject {
        func render(_ text:String,sid:Int,cancelled:()->Bool)throws->[Float]
        func close()throws
    }
    enum Open {
        case ready(any Engine)
        case cleanFailure(Error)
        case partialFailure(any Engine)
    }
    private final class Handle {
        let engine:any Engine
        let sid:Int
        init(_ engine:any Engine,_ sid:Int){self.engine=engine;self.sid=sid}
    }
    enum Failure:Error {case invalidLease,invalidHandle,cancelled}
    static func adapters(approved:[String:Set<String>],packageID:String,
                         compatible:()->Bool,variants:[Variant] = ReaderNeuralSpanishAdapter.variants,open:@escaping (ModelFiles)->Open)->[ReaderNeuralNativeRuntimeOwner.Adapter] {
        guard compatible(),packageID.range(of:#"\A[a-f0-9]{64}\z"#,options:.regularExpression) != nil else{return []}
        return variants.compactMap{variant in
            let choice=ReaderNeuralReadingGate.Choice(voice:variant.voice,packages:[packageID])
            guard approved[variant.voice]==choice.packages else{return nil}
            return .init(runtime:.init(choice:choice,uses:[.reading,.preview,.audio,.daisy],offline:true),
                         fragmentLimit:120,open:{access in
                guard Set(access.directories.keys)==choice.packages,
                      let root=access.directories[packageID] else{return .failedClean(Failure.invalidLease)}
                let files=ModelFiles(model:root.appendingPathComponent("model_int8.onnx"),
                    voices:root.appendingPathComponent("voices.bin"),tokens:root.appendingPathComponent("tokens.txt"),
                    encoder:root.appendingPathComponent("g2p_encoder_int8.onnx"),
                    decoder:root.appendingPathComponent("g2p_decoder_int8.onnx"),
                    tokenizer:root.appendingPathComponent("g2p_tokenizer.json"))
                switch open(files){
                case .ready(let engine):return .opened(Handle(engine,variant.sid))
                case .cleanFailure(let error):return .failedClean(error)
                case .partialFailure(let engine):return .failedPartial(Handle(engine,variant.sid))
                }
            },render:{raw,text,cancelled in
                guard let handle=raw as? Handle else{throw Failure.invalidHandle}
                guard !cancelled() else{throw Failure.cancelled}
                let samples=try handle.engine.render(text,sid:handle.sid,cancelled:cancelled)
                var pcm=ReaderLocalPCM(limit:1_440_044)
                try pcm.append(samples,cancelled:cancelled)
                return try pcm.finish(cancelled:cancelled)
            },close:{raw in
                guard let handle=raw as? Handle else{throw Failure.invalidHandle}
                try handle.engine.close()
            })
        }
    }
}
