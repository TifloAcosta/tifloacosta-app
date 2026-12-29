package com.tifloacosta.nativeprototype

import java.io.File
import java.nio.file.Files
import java.nio.file.LinkOption
import java.security.MessageDigest
import java.util.Locale

/** Block 4: verifies model DATA in an app-private staging directory.
 * No networking, executable loading, activation or production approval here.
 * Caller must exclusively own the staging directory while verifying.
 */
internal object ReaderNeuralModelVerifier {
    data class Artifact(val name: String, val bytes: Long, val sha256: String)
    private val filename = Regex("[A-Za-z0-9][A-Za-z0-9_-]{0,127}\\.(onnx|ort|bin|json|txt|npy)")
    // Preserve the exact filenames the compiled MediaPipe TTS runtime expects.
    // File type eligibility never approves a package, source or runtime.
    private val liteRTSpeechNames = setOf(
        "kokoro_int8_fp16.litertlm", "kokoro_int8_gpu_fp16.litertlm", "phonon_int8.litertlm"
    )
    // Exact names needed by the reviewed iOS 1.8 scope; not a download or runtime approval.
    // Generic GGUF, ZIP/TAR, dictionary, YAML and NPZ names remain ineligible.
    private val nativeSpeechDataNames = setOf(
        "05adc40366e149b69319acd4b28a4919_pt_br_prondict-v1.0.dict",
        "41913ebaa70342058574da74293b7630_magpie_tts_multilingual_357m.nemo.speakers.json",
        "61d57a4ccb064d1e8e3d9f871c571932_heteronyms-052722",
        "74b3e832fe914a569fcd42b51d06b2f1_ipa_dict_nv23.05.txt",
        "7dbc31751f224f2486090d59dc95b9f7_es_ES_nv230301.dict",
        "c5e4ec2af5a14ce294f4b9edcc936535_de_nv230119.heteronym",
        "cf01ab5c48c84f3282ef7888263361e5_de_nv230119.dict",
        "dc7d60d6b15a4651b21c9ca2932b62c6_ipa_cmudict-0.7b_nv23.01.txt",
        "339da71c54b046f98cbcf38ef6d4ff67_hindi_phoneme_merged_phoneme_dict.dict",
        "model_config.yaml",
        "magpie_tts_multilingual_357m.v2607.f16.gguf",
        "nemo_nano_codec_22khz_1.89kbps_21.5fps.decoder.f16.gguf",
        "voices.npz")
    private val hash = Regex("[a-f0-9]{64}")

    fun requiredBytes(artifacts: List<Artifact>): Long? {
        if (artifacts.isEmpty()) return null
        val names = mutableSetOf<String>()
        var total = 0L
        for (a in artifacts) {
            if ((!filename.matches(a.name) && a.name !in liteRTSpeechNames && a.name !in nativeSpeechDataNames) || !names.add(a.name.lowercase(Locale.ROOT)) ||
                a.bytes <= 0 || !hash.matches(a.sha256) || a.bytes > Long.MAX_VALUE - total) return null
            total += a.bytes
        }
        return total
    }

    // java.nio.file is Android API 26+. Future caller must gate this method;
    // do not raise the integrated app's API 24 minimum.
    @androidx.annotation.RequiresApi(26)
    fun verify(directory: File, artifacts: List<Artifact>): Boolean {
        if (requiredBytes(artifacts) == null) return false
        return try {
            val root = directory.toPath()
            if (!Files.isDirectory(root, LinkOption.NOFOLLOW_LINKS)) return false
            val entries = directory.listFiles() ?: return false
            if (entries.map { it.name }.toSet() != artifacts.map { it.name }.toSet()) return false
            artifacts.all { a ->
                val path = root.resolve(a.name)
                if (!Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS) ||
                    Files.size(path) != a.bytes) return@all false
                val digest = MessageDigest.getInstance("SHA-256")
                var count = 0L
                Files.newInputStream(path, LinkOption.NOFOLLOW_LINKS).use { input ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        val n = input.read(buffer)
                        if (n < 0) break
                        if (n.toLong() > a.bytes - count) return@all false
                        digest.update(buffer, 0, n)
                        count += n
                    }
                }
                count == a.bytes && digest.digest().joinToString("") {
                    "%02x".format(it.toInt() and 255)
                } == a.sha256
            }
        } catch (_: Exception) { false }
    }
}
