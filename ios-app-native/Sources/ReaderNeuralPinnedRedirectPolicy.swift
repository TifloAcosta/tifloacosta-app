import Foundation

// Candidate only; not wired into the production transfer.
// The approved manifest, size/SHA256, fresh anonymous requests and visited-URL
// checks remain mandatory independently of this gate.
enum ReaderNeuralPinnedRedirectPolicy {
    private static let hub="huggingface.co"
    private static let cdn="us.aws.cdn.hf.co"
    private static let kokoro="/csukuangfj/kokoro-int8-multi-lang-v1_0/resolve/57adb37fc0e8d4bd430cfc1b8f8c2294945b9af2/"
    private static let g2p="/northlight-ai/gpl-free-multilingual-g2p-onnx/resolve/2df88f5dbfbafc2dc6f23ea126a779578096bcea/"
    private static let kitten="/KittenML/kitten-tts-2-pico/resolve/a5632deac7d92f6178db814d933eba746a97f2dc/"
    private static let supertonic="/csukuangfj2/sherpa-onnx-supertonic-3-tts-int8-2026-05-11/resolve/cca5a0e6c96e1d2c720986bf7e75fcc81dee3ae4/"
    private static let pinnedPaths:Set<String>=[
        supertonic+"duration_predictor.int8.onnx",supertonic+"text_encoder.int8.onnx",supertonic+"vector_estimator.int8.onnx",supertonic+"vocoder.int8.onnx",supertonic+"tts.json",supertonic+"unicode_indexer.bin",supertonic+"voice.bin",
        kitten+"kitten_tts_2_pico_es_int4.onnx",kitten+"voices_es.npz",kitten+"vocab.json",
        kokoro+"model.int8.onnx",kokoro+"voices.bin",kokoro+"tokens.txt",
        g2p+"onnx/g2p_encoder_int8.onnx",g2p+"onnx/g2p_decoder_int8.onnx",g2p+"g2p_tokenizer.json",
        "/OpenMOSS-Team/MOSS-TTS-Nano-100M-ONNX/resolve/1a901c370ea95b087bb36ed0b6e227c51c9801ef/browser_poc_manifest.json",
        "/OpenMOSS-Team/MOSS-TTS-Nano-100M-ONNX/resolve/1a901c370ea95b087bb36ed0b6e227c51c9801ef/moss_tts_decode_step.onnx",
        "/OpenMOSS-Team/MOSS-TTS-Nano-100M-ONNX/resolve/1a901c370ea95b087bb36ed0b6e227c51c9801ef/moss_tts_global_shared.data",
        "/OpenMOSS-Team/MOSS-TTS-Nano-100M-ONNX/resolve/1a901c370ea95b087bb36ed0b6e227c51c9801ef/moss_tts_local_cached_step.onnx",
        "/OpenMOSS-Team/MOSS-TTS-Nano-100M-ONNX/resolve/1a901c370ea95b087bb36ed0b6e227c51c9801ef/moss_tts_local_decoder.onnx",
        "/OpenMOSS-Team/MOSS-TTS-Nano-100M-ONNX/resolve/1a901c370ea95b087bb36ed0b6e227c51c9801ef/moss_tts_local_fixed_sampled_frame.onnx",
        "/OpenMOSS-Team/MOSS-TTS-Nano-100M-ONNX/resolve/1a901c370ea95b087bb36ed0b6e227c51c9801ef/moss_tts_local_shared.data",
        "/OpenMOSS-Team/MOSS-TTS-Nano-100M-ONNX/resolve/1a901c370ea95b087bb36ed0b6e227c51c9801ef/moss_tts_prefill.onnx",
        "/OpenMOSS-Team/MOSS-TTS-Nano-100M-ONNX/resolve/1a901c370ea95b087bb36ed0b6e227c51c9801ef/tokenizer.model",
        "/OpenMOSS-Team/MOSS-TTS-Nano-100M-ONNX/resolve/1a901c370ea95b087bb36ed0b6e227c51c9801ef/tts_browser_onnx_meta.json",
        "/OpenMOSS-Team/MOSS-Audio-Tokenizer-Nano-ONNX/resolve/ceff0d0749bfb3fa2d61149794ec6feef0d1e1ae/codec_browser_onnx_meta.json",
        "/OpenMOSS-Team/MOSS-Audio-Tokenizer-Nano-ONNX/resolve/ceff0d0749bfb3fa2d61149794ec6feef0d1e1ae/moss_audio_tokenizer_decode_full.onnx",
        "/OpenMOSS-Team/MOSS-Audio-Tokenizer-Nano-ONNX/resolve/ceff0d0749bfb3fa2d61149794ec6feef0d1e1ae/moss_audio_tokenizer_decode_shared.data",
        "/OpenMOSS-Team/MOSS-Audio-Tokenizer-Nano-ONNX/resolve/ceff0d0749bfb3fa2d61149794ec6feef0d1e1ae/moss_audio_tokenizer_decode_step.onnx",
        "/OpenMOSS-Team/MOSS-Audio-Tokenizer-Nano-ONNX/resolve/ceff0d0749bfb3fa2d61149794ec6feef0d1e1ae/moss_audio_tokenizer_encode.data",
        "/OpenMOSS-Team/MOSS-Audio-Tokenizer-Nano-ONNX/resolve/ceff0d0749bfb3fa2d61149794ec6feef0d1e1ae/moss_audio_tokenizer_encode.onnx",
        "/nvidia/magpie_tts_multilingual_357m/resolve/19806879b16d3f2ccf28fb112b1bcd16a3c7923e/magpie_tts_multilingual_357m.v2607.f16.gguf",
        "/nvidia/nemo-nano-codec-22khz-1.89kbps-21.5fps/resolve/fc00890b604aa2de298d2641ffc6c5f6caf8c4d7/nemo_nano_codec_22khz_1.89kbps_21.5fps.decoder.f16.gguf",
        "/nvidia/magpie_tts_multilingual_357m/resolve/19806879b16d3f2ccf28fb112b1bcd16a3c7923e/magpie_tts_multilingual_357m.nemo",
        "/litert-community/phonon-31m-en/resolve/e01ceb6d4b3ddbf46f4853a1d8795b02a2d3b550/phonon_int8.litertlm"
    ]
    private static func parse(_ value:String)->URLComponents? {
        guard value.utf8.count<=16384,
              !value.unicodeScalars.contains(where:{$0.value<=32 || $0.value==127 || $0.value==92}),
              value.range(of:"%(00|0a|0d|5c)",options:[.regularExpression,.caseInsensitive])==nil,
              let u=URLComponents(string:value),u.scheme=="https",
              u.host==hub || u.host==cdn,
              u.user==nil,u.password==nil,u.port==nil,u.fragment==nil,
              u.percentEncodedPath.hasPrefix("/"),!u.percentEncodedPath.contains("//"),
              !u.percentEncodedPath.split(separator:"/").contains(where:{$0=="." || $0==".."}),
              u.percentEncodedPath.range(of:"%(2e|2f)",options:[.regularExpression,.caseInsensitive])==nil
        else{return nil}
        return u
    }
    static func next(source:String,current:String,location:String?,status:Int,hops:Int)->String? {
        guard (0...3).contains(hops),[301,302,307,308].contains(status),
              let location,!location.isEmpty,!location.hasPrefix("//"),
              !location.unicodeScalars.contains(where:{$0.value<=32 || $0.value==127 || $0.value==92}),
              let origin=parse(source),origin.host==hub,origin.query==nil,
              pinnedPaths.contains(origin.percentEncodedPath),
              let prior=parse(current),prior.host==hub else{return nil}
        let cache="/api/resolve-cache/models"+origin.percentEncodedPath.replacingOccurrences(of:"/resolve/",with:"/")
        guard current==source || prior.percentEncodedPath==cache,
              let base=prior.url,let resolved=URL(string:location,relativeTo:base)?.absoluteString,
              let target=parse(resolved),resolved != source,resolved != current else{return nil}
        if target.host==hub && target.percentEncodedPath != cache{return nil}
        if target.host==cdn && !target.percentEncodedPath.hasPrefix("/xorbs/") &&
            !target.percentEncodedPath.hasPrefix("/xet-bridge-us/"){return nil}
        return resolved
    }
}
