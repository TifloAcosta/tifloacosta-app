package com.tifloacosta.nativeprototype

/**
 * Exact Android diagnostic model identity, reconciled against the reviewed
 * iOS 1.8 Supertonic package. No runtime, download or production approval is
 * granted by this inventory; the license still requires user assent at release.
 */
internal object ReaderNeuralSupertonicSpec {
    const val base = "https://huggingface.co/csukuangfj2/sherpa-onnx-supertonic-3-tts-int8-2026-05-11/resolve/cca5a0e6c96e1d2c720986bf7e75fcc81dee3ae4/"
    const val licenseName = "OpenRAIL-M"
    const val licenseSource = "https://huggingface.co/Supertone/supertonic-3/resolve/3cadd1ee6394adea1bd021217a0e650ede09a323/LICENSE"
    const val licenseBytes = 15007L
    const val licenseSHA256 = "0d944a9110fed9a9602d60e0423a272903e7bd21ab060490774efc77c2275e9f"
    data class FilePin(val remoteName: String, val name: String, val bytes: Long, val sha256: String) {
        val source: String get() = base + remoteName
        val artifact: ReaderNeuralModelVerifier.Artifact
            get() = ReaderNeuralModelVerifier.Artifact(name, bytes, sha256)
    }
    val files = listOf(
        FilePin("duration_predictor.int8.onnx", "duration_predictor_int8.onnx", 3700147L, "c3eb91414d5ff8a7a239b7fe9e34e7e2bf8a8140d8375ffb14718b1c639325db"),
        FilePin("text_encoder.int8.onnx", "text_encoder_int8.onnx", 36416150L, "c7befd5ea8c3119769e8a6c1486c4edc6a3bc8365c67621c881bbb774b9902ff"),
        FilePin("vector_estimator.int8.onnx", "vector_estimator_int8.onnx", 78400833L, "20cd86fa5c6effedfda0e7cffe5b0569ca401c440a0c3a1d72bf39286c0db3fd"),
        FilePin("vocoder.int8.onnx", "vocoder_int8.onnx", 25991073L, "e923d60f53f95eb1ce235f1dc33ec56d9c057823c96fa6f8acf98f32b0da6152"),
        FilePin("tts.json", "tts.json", 8253L, "42078d3aef1cd43ab43021f3c54f47d2d75ceb4e75f627f118890128b06a0d09"),
        FilePin("unicode_indexer.bin", "unicode_indexer.bin", 262144L, "8402ca48e5189a8950138580b0fff64db6f072f24ac07cd54ba8b2fbb9883b30"),
        FilePin("voice.bin", "voice.bin", 517168L, "67d5209b0ee8ce6c74105ffbe12fe6a7628aea3b4ba2fcb308a4a67938a93ce8")
    )
    data class Variant(val speaker: Int, val name: String, val language: String) {
        val id: String get() = "supertonic3:$name:$language"
    }
    private val speakers = listOf("F1", "F2", "F3", "F4", "F5", "M1", "M2", "M3", "M4", "M5")
    private val locales = listOf("es", "en", "de", "fr", "it", "pt", "ko", "ja", "hi", "ar")
    val variants = speakers.mapIndexed { i, name -> Variant(i, name, "es") } +
        speakers.mapIndexedNotNull { i, name ->
            if (i == 0) null else Variant(i, name, locales[i])
        }
}
