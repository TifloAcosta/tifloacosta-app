package com.tifloacosta.nativeprototype

/** Exact voice identities and variants of the published iOS 1.8 catalog.
 * This is inventory scope, not approval of any Android runtime or download.
 */
internal object ReaderNeuralAndroid18Scope {
    private val identities = mapOf(
        "kokoro:af_alloy" to listOf("kokoro", "af_alloy", "en-US", "en-US"),
        "kokoro:af_aoede" to listOf("kokoro", "af_aoede", "en-US", "en-US"),
        "kokoro:af_bella" to listOf("kokoro", "af_bella", "en-US", "en-US"),
        "kokoro:af_heart" to listOf("kokoro", "af_heart", "en-US", "en-US"),
        "kokoro:af_jessica" to listOf("kokoro", "af_jessica", "en-US", "en-US"),
        "kokoro:af_kore" to listOf("kokoro", "af_kore", "en-US", "en-US"),
        "kokoro:af_nicole" to listOf("kokoro", "af_nicole", "en-US", "en-US"),
        "kokoro:af_nova" to listOf("kokoro", "af_nova", "en-US", "en-US"),
        "kokoro:af_river" to listOf("kokoro", "af_river", "en-US", "en-US"),
        "kokoro:af_sarah" to listOf("kokoro", "af_sarah", "en-US", "en-US"),
        "kokoro:af_sky" to listOf("kokoro", "af_sky", "en-US", "en-US"),
        "kokoro:am_adam" to listOf("kokoro", "am_adam", "en-US", "en-US"),
        "kokoro:am_echo" to listOf("kokoro", "am_echo", "en-US", "en-US"),
        "kokoro:am_eric" to listOf("kokoro", "am_eric", "en-US", "en-US"),
        "kokoro:am_fenrir" to listOf("kokoro", "am_fenrir", "en-US", "en-US"),
        "kokoro:am_liam" to listOf("kokoro", "am_liam", "en-US", "en-US"),
        "kokoro:am_michael" to listOf("kokoro", "am_michael", "en-US", "en-US"),
        "kokoro:am_onyx" to listOf("kokoro", "am_onyx", "en-US", "en-US"),
        "kokoro:am_puck" to listOf("kokoro", "am_puck", "en-US", "en-US"),
        "kokoro:am_santa" to listOf("kokoro", "am_santa", "en-US", "en-US"),
        "kokoro:bf_alice" to listOf("kokoro", "bf_alice", "en-GB", "en-GB"),
        "kokoro:bf_emma" to listOf("kokoro", "bf_emma", "en-GB", "en-GB"),
        "kokoro:bf_isabella" to listOf("kokoro", "bf_isabella", "en-GB", "en-GB"),
        "kokoro:bf_lily" to listOf("kokoro", "bf_lily", "en-GB", "en-GB"),
        "kokoro:bm_daniel" to listOf("kokoro", "bm_daniel", "en-GB", "en-GB"),
        "kokoro:bm_fable" to listOf("kokoro", "bm_fable", "en-GB", "en-GB"),
        "kokoro:bm_george" to listOf("kokoro", "bm_george", "en-GB", "en-GB"),
        "kokoro:bm_lewis" to listOf("kokoro", "bm_lewis", "en-GB", "en-GB"),
        "kokoro:ef_dora" to listOf("kokoro", "ef_dora", "es", "es"),
        "kokoro:em_alex" to listOf("kokoro", "em_alex", "es", "es"),
        "kokoro:em_santa" to listOf("kokoro", "em_santa", "es", "es"),
        "kokoro:ff_siwis" to listOf("kokoro", "ff_siwis", "fr", "fr"),
        "kokoro:if_sara" to listOf("kokoro", "if_sara", "it", "it"),
        "kokoro:im_nicola" to listOf("kokoro", "im_nicola", "it", "it"),
        "kokoro:jf_alpha" to listOf("kokoro", "jf_alpha", "ja", "ja"),
        "kokoro:jf_gongitsune" to listOf("kokoro", "jf_gongitsune", "ja", "ja"),
        "kokoro:jf_nezumi" to listOf("kokoro", "jf_nezumi", "ja", "ja"),
        "kokoro:jf_tebukuro" to listOf("kokoro", "jf_tebukuro", "ja", "ja"),
        "kokoro:jm_kumo" to listOf("kokoro", "jm_kumo", "ja", "ja"),
        "kokoro:pf_dora" to listOf("kokoro", "pf_dora", "pt-BR", "pt-BR"),
        "kokoro:pm_alex" to listOf("kokoro", "pm_alex", "pt-BR", "pt-BR"),
        "kokoro:pm_santa" to listOf("kokoro", "pm_santa", "pt-BR", "pt-BR"),
        "kokoro:zf_xiaobei" to listOf("kokoro", "zf_xiaobei", "zh-CN", "zh-CN"),
        "kokoro:zf_xiaoni" to listOf("kokoro", "zf_xiaoni", "zh-CN", "zh-CN"),
        "kokoro:zf_xiaoxiao" to listOf("kokoro", "zf_xiaoxiao", "zh-CN", "zh-CN"),
        "kokoro:zf_xiaoyi" to listOf("kokoro", "zf_xiaoyi", "zh-CN", "zh-CN"),
        "kokoro:zm_yunjian" to listOf("kokoro", "zm_yunjian", "zh-CN", "zh-CN"),
        "kokoro:zm_yunxi" to listOf("kokoro", "zm_yunxi", "zh-CN", "zh-CN"),
        "kokoro:zm_yunxia" to listOf("kokoro", "zm_yunxia", "zh-CN", "zh-CN"),
        "kokoro:zm_yunyang" to listOf("kokoro", "zm_yunyang", "zh-CN", "zh-CN"),
        "supertonic3:F1:es" to listOf("supertonic3", "F1", "es", "es"),
        "supertonic3:F2:en" to listOf("supertonic3", "F2", "en", "en"),
        "supertonic3:F3:de" to listOf("supertonic3", "F3", "de", "de"),
        "supertonic3:F4:fr" to listOf("supertonic3", "F4", "fr", "fr"),
        "supertonic3:F5:it" to listOf("supertonic3", "F5", "it", "it"),
        "supertonic3:M1:pt" to listOf("supertonic3", "M1", "pt", "pt"),
        "supertonic3:M2:ko" to listOf("supertonic3", "M2", "ko", "ko"),
        "supertonic3:M3:ja" to listOf("supertonic3", "M3", "ja", "ja"),
        "supertonic3:M4:hi" to listOf("supertonic3", "M4", "hi", "hi"),
        "supertonic3:M5:ar" to listOf("supertonic3", "M5", "ar", "ar"),
        "supertonic3:F2:es" to listOf("supertonic3", "F2", "es", "es"),
        "supertonic3:F3:es" to listOf("supertonic3", "F3", "es", "es"),
        "supertonic3:F4:es" to listOf("supertonic3", "F4", "es", "es"),
        "supertonic3:F5:es" to listOf("supertonic3", "F5", "es", "es"),
        "supertonic3:M1:es" to listOf("supertonic3", "M1", "es", "es"),
        "supertonic3:M2:es" to listOf("supertonic3", "M2", "es", "es"),
        "supertonic3:M3:es" to listOf("supertonic3", "M3", "es", "es"),
        "supertonic3:M4:es" to listOf("supertonic3", "M4", "es", "es"),
        "supertonic3:M5:es" to listOf("supertonic3", "M5", "es", "es"),
        "kitten-pico-es:elena:es" to listOf("kitten-pico-es", "elena", "es", "es"),
        "kitten-pico-es:mateo:es" to listOf("kitten-pico-es", "mateo", "es", "es"),
        "kitten-pico-es:pablo:es" to listOf("kitten-pico-es", "pablo", "es", "es"),
        "kitten-pico-es:sofia:es" to listOf("kitten-pico-es", "sofia", "es", "es"),
        "magpie:0:es" to listOf("magpie", "0", "es", "es"),
        "magpie:1:en" to listOf("magpie", "1", "en", "en"),
        "magpie:2:de" to listOf("magpie", "2", "de", "de"),
        "magpie:3:fr" to listOf("magpie", "3", "fr", "fr"),
        "magpie:4:it" to listOf("magpie", "4", "it", "it"),
        "magpie:3:ko" to listOf("magpie", "3", "ko", "ko"),
        "magpie:4:hi" to listOf("magpie", "4", "hi", "hi"),
        "magpie:1:vi" to listOf("magpie", "1", "vi", "vi"),
        "magpie:4:es" to listOf("magpie", "4", "es", "es"),
        "magpie:0:pt-BR" to listOf("magpie", "0", "pt-BR", "pt-BR"),
        "magpie:0:ar-MSA" to listOf("magpie", "0", "ar", "ar-MSA"),
        "magpie:0:ar-AE" to listOf("magpie", "0", "ar-AE", "ar-AE"),
        "magpie:0:ar-SA" to listOf("magpie", "0", "ar-SA", "ar-SA")
    )
    val voiceIDs: Set<String> get() = identities.keys
    val engines: Set<String> get() = identities.values.map { it[0] }.toSet()
    fun exactIDs(ids: Collection<String>): Boolean = ids.size == identities.size && ids.toSet() == voiceIDs
    fun localeForVoice(id:String):String? = identities[id]?.get(2)
    fun accepts(voice: ReaderNeuralCatalog.Voice): Boolean =
        identities[voice.id] == listOf(voice.engine,voice.providerVoice,voice.locale,voice.providerLocale)
    fun uses(manifest: ReaderNeuralApprovedManifest.Compiled, runtime: ReaderNeuralReadingGate.Runtime): Set<ReaderNeuralReadingGate.Use> {
        // Preview-only diagnostic bindings cannot silently gain book/export access.
        if (!manifest.public18 || !exactIDs(manifest.voices.keys) ||
            !runtime.offline || runtime.uses != setOf(ReaderNeuralReadingGate.Use.PREVIEW) ||
            manifest.voices[runtime.choice.voice]?.toSet() != runtime.choice.packages ||
            runtime.choice.packages.isEmpty()) return runtime.uses
        return ReaderNeuralReadingGate.Use.entries.toSet()
    }
}
