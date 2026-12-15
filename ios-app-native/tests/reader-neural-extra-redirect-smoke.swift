import Foundation
@main struct ExtraRedirectSmoke {
    static func main() {
        let paths = [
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
            "/litert-community/phonon-31m-en/resolve/e01ceb6d4b3ddbf46f4853a1d8795b02a2d3b550/phonon_int8.litertlm"
        ]
        let cdn = "https://us.aws.cdn.hf.co/xet-bridge-us/model?signature=opaque"
        for path in paths {
            let origin = "https://huggingface.co"+path
            let cache = "/api/resolve-cache/models"+path.replacingOccurrences(of:"/resolve/",with:"/")
            let cacheURL = "https://huggingface.co"+cache
            precondition(ReaderNeuralTransferPolicy.validSource(origin), "Invalid pinned source: "+origin)
            precondition(ReaderNeuralPinnedRedirectPolicy.next(source:origin,current:origin,location:cdn,status:302,hops:0)==cdn)
            precondition(ReaderNeuralPinnedRedirectPolicy.next(source:origin,current:origin,location:cache,status:302,hops:0)==cacheURL)
            precondition(ReaderNeuralPinnedRedirectPolicy.next(source:origin,current:cacheURL,location:cdn,status:302,hops:1)==cdn)
            for bad in ["https://evil.invalid/xet-bridge-us/model", "https://us.aws.cdn.hf.co/not-approved/model", "https://huggingface.co/other/model", "//us.aws.cdn.hf.co/xet-bridge-us/model"] {
                precondition(ReaderNeuralPinnedRedirectPolicy.next(source:origin,current:origin,location:bad,status:302,hops:0)==nil)
            }
            let altered = origin+".unapproved"
            precondition(ReaderNeuralPinnedRedirectPolicy.next(source:altered,current:altered,location:cdn,status:302,hops:0)==nil)
        }
        print("Exact extra model redirect paths verified: \(paths.count)")
    }
}
