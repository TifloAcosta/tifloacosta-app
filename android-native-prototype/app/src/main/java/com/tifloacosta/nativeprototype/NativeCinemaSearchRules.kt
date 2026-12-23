package com.tifloacosta.nativeprototype

import java.net.URI
import java.net.URLEncoder
import java.text.Normalizer
import java.util.Locale

/** Search hints, not a guarantee of availability or audio-description rights. */
internal object NativeCinemaSearchRules {
    val kinds = listOf("allKinds", "peliculas", "series", "documentales", "cortometrajes")
    private val sourceKinds = mapOf(
        "audesc-es" to kinds.drop(1).toSet(),
        "audesc-latino" to setOf("peliculas", "series", "documentales"),
        "audiocinemateca" to kinds.drop(1).toSet(),
        "mercosur-pt" to setOf("cortometrajes"),
        "tape-territory" to setOf("peliculas"),
        "movies-for-the-blind" to setOf("peliculas"),
        "cinema-accessibile" to setOf("cortometrajes"),
        "rai-play-sound" to kinds.drop(1).toSet(),
        "cineaudioteca" to setOf("peliculas", "series", "documentales"),
        "tela-brasil" to setOf("peliculas", "documentales", "cortometrajes"),
        "rtp-play" to setOf("peliculas", "series", "documentales"),
        "nfb" to setOf("peliculas", "documentales", "cortometrajes"),
        "pbs" to setOf("peliculas", "series", "documentales"),
        "abc" to setOf("peliculas", "series", "documentales"),
        "nhb" to setOf("peliculas", "documentales"),
        "spcine" to setOf("peliculas", "series"),
        "tubi" to setOf("peliculas", "series"),
        "bbc-iplayer" to setOf("peliculas", "series", "documentales"),
        "pluto" to setOf("peliculas", "series"),
        "plex-ad" to setOf("peliculas", "series"),
        "play-suisse-de" to setOf("peliculas", "series"),
        "ami" to setOf("series", "documentales"),
        "ami-fr" to setOf("series", "documentales"),
        "ard" to setOf("peliculas", "series", "documentales"),
        "arte" to setOf("peliculas", "series", "documentales", "cortometrajes"),
        "arte-de" to setOf("peliculas", "series", "documentales")
    )
    fun sourceSupports(sourceId: String, kind: String): Boolean =
        sourceId in sourceKinds && kind in kinds && (kind == "allKinds" || sourceId.startsWith("audesc-") || kind in sourceKinds.getValue(sourceId))

    private fun normalized(s: String) = Normalizer.normalize(s, Normalizer.Form.NFD)
        .replace(Regex("\\p{M}+"), "").lowercase(Locale.ROOT).trim()

    /** The closest classified folder wins; the authorized root itself is not a classification. */
    fun driveKind(folders: List<String>): String? {
        for (folder in folders.drop(1).asReversed()) {
            val name = normalized(folder)
            when {
                "documental" in name -> return "documentales"
                "cortometraje" in name || "cortos" in name -> return "cortometrajes"
                "series" in name -> return "series"
                "pelicula" in name || "cine por orden" in name -> return "peliculas"
            }
        }
        return null
    }

    fun arteKind(genre: String): String? = when (normalized(genre)) {
        "film", "long metrage", "telefilm" -> "peliculas"
        "serie" -> "series"
        "documentaire" -> "documentales"
        "court metrage" -> "cortometrajes"
        else -> null
    }

    /** Unknown categories are retained as unconfirmed, matching iOS search behaviour. */
    fun permitsKind(selected: String, actual: String?): Boolean =
        selected == "allKinds" || actual == null || actual == selected

    fun audioLanguageMatches(selected: String, code: String): Boolean = when (selected) {
        "allLanguages", "spanish" -> true
        "spain" -> code.trim() == "1"
        "latino" -> code.trim() == "2"
        else -> false
    }

    private fun encoded(value: String) = URLEncoder.encode(value, "UTF-8")
    private fun term(value: String) = value.trim().replace(Regex("[\\p{Cntrl}\"“”]+"), " ")
        .replace(Regex("\\s+"), " ").trim().take(200).trim()

    private fun scope(source: NativeCinemaSource): String? {
        if (source.id == "rtp-play") return "www.rtp.pt/play"
        return runCatching {
            val uri = URI(requireNotNull(source.url))
            require(uri.scheme == "https" && uri.userInfo == null && uri.port == -1)
            requireNotNull(uri.host).also { require(it.matches(Regex("[A-Za-z0-9.-]+"))) }
        }.getOrNull()
    }

    private fun google(q: String) = "https://www.google.com/search?q=" + encoded(q)
    private fun qualifier(source: NativeCinemaSource) = when {
        source.id == "nfb" -> "(\"described video\" OR \"audio description\")"
        "french" in source.languages -> "audiodescription"
        "german" in source.languages -> "(Audiodeskription OR Hörfassung OR Hörfilm)"
        "italian" in source.languages -> "audiodescrizione"
        "portuguese" in source.languages -> "(audiodescrição OR \"áudio descrição\")"
        source.languages.any { it == "spain" || it == "latino" } -> "audiodescripción"
        else -> "\"audio description\""
    }

    /** Called only when the user explicitly opens an external search. No background requests. */
    fun providerUrl(source: NativeCinemaSource, query: String): String? {
        val title = term(query).takeIf { it.isNotBlank() } ?: return null
        val host = scope(source) ?: return null
        return google("site:$host \"$title\" " + qualifier(source))
    }

    fun combinedUrl(sources: List<NativeCinemaSource>, query: String): String? {
        val title = term(query).takeIf { it.isNotBlank() } ?: return null
        val hosts = sources.mapNotNull(::scope).distinct().sorted()
        if (hosts.isEmpty()) return null
        val sites = hosts.joinToString(" OR ") { "site:$it" }
        val variants = "\"audio description\" OR \"described video\" OR audiodescripción OR audiodescription OR Audiodeskription OR Hörfassung OR Hörfilm OR audiodescrizione OR audiodescrição OR \"áudio descrição\""
        return google("\"$title\" ($sites) ($variants)")
    }

    fun adpUrl(query: String, provider: String? = null): String? {
        val title = term(query).takeIf { it.isNotBlank() } ?: return null
        if (provider != null && provider !in setOf("Tubi", "Pluto", "Plex")) return null
        return "https://adp.acb.org/adp-search?title=" + encoded(title) +
            if (provider != null) "&" + encoded("provider_filter[$provider]") + "=" + encoded(provider) else ""
    }

    fun frenchUrl(query: String, freeOnly: Boolean): String? {
        val title = term(query).takeIf { it.isNotBlank() } ?: return null
        return "https://audiodescription.beta.gouv.fr/recherche?search=" + encoded(title) +
            if (freeOnly) "&is_free=1" else ""
    }
}
