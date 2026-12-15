import Foundation

// Published Sherpa v1.0 speaker IDs, not the display order of the app catalog.
// https://k2-fsa.github.io/sherpa/onnx/tts/all/Chinese-English/kokoro-multi-lang-v1_0.html
enum ReaderNeuralKokoroInventory {
    struct Entry {
        let voice: String
        let sid: Int
        let locale: String
    }
    static let entries: [Entry] = [
        .init(voice: "kokoro:af_alloy", sid: 0, locale: "en-US"),
        .init(voice: "kokoro:af_aoede", sid: 1, locale: "en-US"),
        .init(voice: "kokoro:af_bella", sid: 2, locale: "en-US"),
        .init(voice: "kokoro:af_heart", sid: 3, locale: "en-US"),
        .init(voice: "kokoro:af_jessica", sid: 4, locale: "en-US"),
        .init(voice: "kokoro:af_kore", sid: 5, locale: "en-US"),
        .init(voice: "kokoro:af_nicole", sid: 6, locale: "en-US"),
        .init(voice: "kokoro:af_nova", sid: 7, locale: "en-US"),
        .init(voice: "kokoro:af_river", sid: 8, locale: "en-US"),
        .init(voice: "kokoro:af_sarah", sid: 9, locale: "en-US"),
        .init(voice: "kokoro:af_sky", sid: 10, locale: "en-US"),
        .init(voice: "kokoro:am_adam", sid: 11, locale: "en-US"),
        .init(voice: "kokoro:am_echo", sid: 12, locale: "en-US"),
        .init(voice: "kokoro:am_eric", sid: 13, locale: "en-US"),
        .init(voice: "kokoro:am_fenrir", sid: 14, locale: "en-US"),
        .init(voice: "kokoro:am_liam", sid: 15, locale: "en-US"),
        .init(voice: "kokoro:am_michael", sid: 16, locale: "en-US"),
        .init(voice: "kokoro:am_onyx", sid: 17, locale: "en-US"),
        .init(voice: "kokoro:am_puck", sid: 18, locale: "en-US"),
        .init(voice: "kokoro:am_santa", sid: 19, locale: "en-US"),
        .init(voice: "kokoro:bf_alice", sid: 20, locale: "en-GB"),
        .init(voice: "kokoro:bf_emma", sid: 21, locale: "en-GB"),
        .init(voice: "kokoro:bf_isabella", sid: 22, locale: "en-GB"),
        .init(voice: "kokoro:bf_lily", sid: 23, locale: "en-GB"),
        .init(voice: "kokoro:bm_daniel", sid: 24, locale: "en-GB"),
        .init(voice: "kokoro:bm_fable", sid: 25, locale: "en-GB"),
        .init(voice: "kokoro:bm_george", sid: 26, locale: "en-GB"),
        .init(voice: "kokoro:bm_lewis", sid: 27, locale: "en-GB"),
        .init(voice: "kokoro:ef_dora", sid: 28, locale: "es"),
        .init(voice: "kokoro:em_alex", sid: 29, locale: "es"),
        .init(voice: "kokoro:ff_siwis", sid: 30, locale: "fr"),
        .init(voice: "kokoro:hf_alpha", sid: 31, locale: "hi"),
        .init(voice: "kokoro:hf_beta", sid: 32, locale: "hi"),
        .init(voice: "kokoro:hm_omega", sid: 33, locale: "hi"),
        .init(voice: "kokoro:hm_psi", sid: 34, locale: "hi"),
        .init(voice: "kokoro:if_sara", sid: 35, locale: "it"),
        .init(voice: "kokoro:im_nicola", sid: 36, locale: "it"),
        .init(voice: "kokoro:jf_alpha", sid: 37, locale: "ja"),
        .init(voice: "kokoro:jf_gongitsune", sid: 38, locale: "ja"),
        .init(voice: "kokoro:jf_nezumi", sid: 39, locale: "ja"),
        .init(voice: "kokoro:jf_tebukuro", sid: 40, locale: "ja"),
        .init(voice: "kokoro:jm_kumo", sid: 41, locale: "ja"),
        .init(voice: "kokoro:pf_dora", sid: 42, locale: "pt-BR"),
        .init(voice: "kokoro:pm_alex", sid: 43, locale: "pt-BR"),
        .init(voice: "kokoro:pm_santa", sid: 44, locale: "pt-BR"),
        .init(voice: "kokoro:zf_xiaobei", sid: 45, locale: "zh-CN"),
        .init(voice: "kokoro:zf_xiaoni", sid: 46, locale: "zh-CN"),
        .init(voice: "kokoro:zf_xiaoxiao", sid: 47, locale: "zh-CN"),
        .init(voice: "kokoro:zf_xiaoyi", sid: 48, locale: "zh-CN"),
        .init(voice: "kokoro:zm_yunjian", sid: 49, locale: "zh-CN"),
        .init(voice: "kokoro:zm_yunxi", sid: 50, locale: "zh-CN"),
        .init(voice: "kokoro:zm_yunxia", sid: 51, locale: "zh-CN"),
        .init(voice: "kokoro:zm_yunyang", sid: 52, locale: "zh-CN"),
        .init(voice: "kokoro:em_santa", sid: 53, locale: "es")
    ]
    // Preserve all 54 immutable model SIDs; only the four Hindi voices are deferred for iOS 1.7.3.
    static var releaseEntries: [Entry] { entries.filter { !(31...34).contains($0.sid) } }
    // The pinned neural G2P supports en/fr/es/ja. Japanese needs separate
    // segmentation; other languages need a suitable verified frontend.
    // UK accent and English contextual homographs are not yet certified.
    static func diagnosticLanguage(sid: Int) -> String? {
        guard let entry = releaseEntries.first(where: { $0.sid == sid }) else { return nil }
        switch entry.locale {
        case "es": return "es"
        case "en-US", "en-GB": return "en"
        case "fr": return "fr"
        #if TIFLO_KOKORO_EXTENDED_DIAGNOSTIC
        case "it", "ja", "pt-BR", "zh-CN": return entry.locale
        #endif
        default: return nil
        }
    }
    static var diagnosticVariants: [ReaderNeuralSpanishAdapter.Variant] {
        releaseEntries.filter { diagnosticLanguage(sid: $0.sid) != nil }.map {
            .init(voice: $0.voice, sid: $0.sid)
        }
    }
}
