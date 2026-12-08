package com.tifloacosta.nativeprototype

import org.json.JSONObject
import java.net.URI
import java.security.MessageDigest

/** Block 3 research inventory, no download, selection or external synthesis. */
internal class ReaderNeuralCatalog private constructor(
    val engines: List<Engine>, val voices: List<Voice>, private val trustedHosts: Set<String>
) {
    data class Engine(val id: String, val name: String, val locales: List<String>,
        val minApi: Int?, val iosMin: Int?, val modelBytes: Long?, val modelScope: String?,
        val notes: List<String>, val evidenceRuns: List<Long>)
    data class Voice(val id: String, val engine: String, val providerVoice: String,
        val locale: String, val providerLocale: String, val evidenceRun: Long, val preview: Preview?)
    data class Preview(val rightsApproved: Boolean, val voiceId: String, val locale: String,
        val url: String, val sha256: String, val bytes: Int, val mimeType: String, val durationSeconds: Double)
    sealed class Compatibility {
        data object Unknown : Compatibility()
        data class IncompatibleRoute(val minimum: Int) : Compatibility()
        data object Evaluation : Compatibility()
    }
    companion object {
        const val MAX_PREVIEW_BYTES = 4 * 1024 * 1024
        const val MAX_PREVIEW_SECONDS = 30.0
        private val hosts = setOf("tifloacosta.com", "www.tifloacosta.com")
        private val localePattern = Regex("[a-z]{2,3}(-[A-Z][a-z]{3})?(-([A-Z]{2}|[0-9]{3}))?")
        private val hashPattern = Regex("[a-f0-9]{64}")
        private fun JSONObject.strings(name: String): List<String> =
            getJSONArray(name).let { a -> List(a.length()) { a.getString(it) } }
        private fun JSONObject.longs(name: String): List<Long> =
            getJSONArray(name).let { a -> List(a.length()) { a.getLong(it) } }
        private fun JSONObject.objects(name: String): List<JSONObject> =
            getJSONArray(name).let { a -> List(a.length()) { a.getJSONObject(it) } }
        private fun JSONObject.optionalInt(name: String): Int? =
            if (isNull(name)) null else getInt(name).also { require(it > 0) }
        fun decode(bytes: ByteArray): ReaderNeuralCatalog {
            require(bytes.size <= 512 * 1024)
            val root = JSONObject(bytes.toString(Charsets.UTF_8))
            val minimum = root.getJSONObject("minimumApp")
            val p = root.getJSONObject("previewPolicy")
            require(root.getInt("schemaVersion") == 1 &&
                root.getString("purpose") == "research-inventory-not-download-catalog" &&
                minimum.getInt("ios") == 17 && minimum.getInt("androidApi") == 24 && minimum.getInt("androidPrototypeApi") == 26 &&
                p.getBoolean("allowOnlyApprovedSamples") && !p.getBoolean("allowUserText") &&
                !p.getBoolean("downloadModelForPreview") && !p.getBoolean("allowRemoteSynthesis") &&
                !p.getBoolean("allowPaidServices") && p.getBoolean("requireHashAndSize") && p.getBoolean("requireHttps"))
            val trusted = p.strings("trustedHosts").toSet()
            require(hosts.containsAll(trusted))
            val engineIds = mutableSetOf<String>()
            val engines = root.objects("engines").map { e ->
                val id = e.getString("id")
                val locales = e.strings("locales")
                val notes = e.strings("notes")
                val evidence = e.longs("evidenceRuns")
                val route = e.optJSONObject("route")
                val model = e.optJSONObject("model")
                val size = model?.getLong("bytes")
                val scope = model?.getString("scope")
                require(id.isNotBlank() && engineIds.add(id) && e.getString("name").isNotBlank() &&
                    e.getString("availability") == "evaluation" && !e.getBoolean("distributionApproved") &&
                    !e.getBoolean("localRuntimeValidated") && notes.isNotEmpty() && evidence.isNotEmpty() &&
                    locales.all { localePattern.matches(it) } &&
                    (model == null || (size != null && size > 0 && !scope.isNullOrBlank())))
                Engine(id, e.getString("name"), locales, route?.optionalInt("androidMinApi"),
                    route?.optionalInt("iosMin"), size, scope, notes, evidence)
            }
            val byId = engines.associateBy { it.id }
            val ids = mutableSetOf<String>()
            val pairs = mutableSetOf<List<String>>()
            val voices = root.objects("voices").map { v ->
                val preview = v.optJSONObject("preview")?.let { q ->
                    Preview(q.getBoolean("rightsApproved"), q.getString("voiceId"), q.getString("locale"),
                        q.getString("url"), q.getString("sha256"), q.getInt("bytes"),
                        q.getString("mimeType"), q.getDouble("durationSeconds"))
                }
                require(v.isNull("preview") || preview != null)
                val voice = Voice(v.getString("id"), v.getString("engine"), v.getString("providerVoice"),
                    v.getString("locale"), v.getString("providerLocale"), v.getLong("evidenceRun"), preview)
                val e = requireNotNull(byId[voice.engine])
                require(voice.id.isNotBlank() && ids.add(voice.id) && voice.providerVoice.isNotBlank() &&
                    voice.providerLocale.isNotBlank() && pairs.add(listOf(voice.engine,voice.providerVoice,voice.providerLocale)) &&
                    voice.locale in e.locales && voice.evidenceRun in e.evidenceRuns)
                voice
            }
            val catalog = ReaderNeuralCatalog(engines, voices, trusted)
            require(voices.all { it.preview == null || catalog.approvedPreview(it) != null })
            return catalog
        }
    }
    fun filtered(locale: String?): List<Voice> {
        if (locale.isNullOrEmpty()) return voices.toList()
        if (!localePattern.matches(locale)) return emptyList()
        return voices.filter { if ('-' in locale) it.locale == locale else it.locale.substringBefore('-') == locale }
    }
    fun compatibility(engine: Engine, api: Int?): Compatibility {
        if (api == null || api <= 0) return Compatibility.Unknown
        val minimum = engine.minApi
        if (minimum != null && api < minimum) return Compatibility.IncompatibleRoute(minimum)
        return Compatibility.Evaluation
    }
    fun approvedPreview(voice: Voice): Preview? {
        val p = voice.preview ?: return null
        if (!p.rightsApproved || p.voiceId != voice.id || p.locale != voice.locale ||
            p.bytes !in 1..MAX_PREVIEW_BYTES || !p.durationSeconds.isFinite() ||
            p.durationSeconds <= 0 || p.durationSeconds > MAX_PREVIEW_SECONDS ||
            p.mimeType !in setOf("audio/wav","audio/mpeg","audio/mp4") || !hashPattern.matches(p.sha256)) return null
        val u = runCatching { URI(p.url) }.getOrNull() ?: return null
        if (u.scheme != "https" || u.host !in hosts || u.host !in trustedHosts ||
            u.userInfo != null || u.port != -1 || u.rawQuery != null || u.rawFragment != null ||
            u.path.isNullOrBlank() || u.path == "/") return null
        return p
    }
    fun verifySample(bytes: ByteArray, voice: Voice): Boolean {
        val p = approvedPreview(voice) ?: return false
        if (bytes.size != p.bytes) return false
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it.toInt() and 255) }
        return digest == p.sha256
    }
    @Suppress("UNUSED_PARAMETER")
    fun canDownload(voice: Voice) = false
    @Suppress("UNUSED_PARAMETER")
    fun canSelectForReading(voice: Voice) = false
}
