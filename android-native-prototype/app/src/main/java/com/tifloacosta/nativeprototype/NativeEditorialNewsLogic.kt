package com.tifloacosta.nativeprototype

import java.text.Normalizer
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

/** Editorial catalogue filters use explicit metadata, not language detection or fabricated sources. */
internal object NativeEditorialNewsLogic {
    val languageCodes = listOf("app", "all", "es", "en", "pt", "fr", "it", "de")
    fun languageScope(items: List<CatalogItem>, selected: String, appLanguage: String): List<CatalogItem> {
        val code = if (selected == "app") appLanguage else selected
        return if(code == "all") items else items.filter { it.language.equals(code,ignoreCase=true) }
    }
    fun sources(items: List<CatalogItem>) = items.map { it.sourceName.trim() }.filter { it.isNotBlank() }
        .distinct().sortedWith(compareBy { it.lowercase(Locale.ROOT) })

    fun body(item: CatalogItem): String = item.body.trim().ifBlank { item.summary.trim() }
    fun canTranslate(item: CatalogItem, targetLanguage: String): Boolean =
        item.language != targetLanguage && item.language in languageCodes.drop(2) &&
            targetLanguage in languageCodes.drop(2) && body(item).length in 1..60_000

    fun isSummaryOnly(item: CatalogItem) = item.body.isBlank() && item.summary.isNotBlank()
    fun publication(item: CatalogItem, language: String): String? = runCatching {
        OffsetDateTime.parse(item.publishedAt).atZoneSameInstant(ZoneId.systemDefault())
            .format(DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM,FormatStyle.SHORT)
                .withLocale(Locale.forLanguageTag(language)))
    }.getOrNull()

    private fun normalized(s: String) = Normalizer.normalize(s,Normalizer.Form.NFD)
        .replace(Regex("\\p{M}+"),"").lowercase(Locale.ROOT)
    fun matching(items: List<CatalogItem>, category: String, source: String, query: String): List<CatalogItem> {
        if(category.isEmpty() && source.isEmpty() && query.isBlank()) return emptyList()
        val terms = normalized(query).trim().split(Regex("\\s+")).filter { it.isNotBlank() }
        return items.asSequence()
            .filter { category.isEmpty() || category == "all" || category in it.categories }
            .filter { source.isEmpty() || it.sourceName.trim() == source }
            .filter {
                if (terms.isEmpty()) true else {
                    val text = normalized(listOf(it.title,it.sourceName,it.summary,it.body,it.categories.joinToString(" ")).joinToString(" "))
                    terms.all { term -> term in text }
                }
            }.sortedWith(compareByDescending<CatalogItem> { it.newsDate }.thenBy { it.id }).toList()
    }

    /** Only explicit, recognized YouTube URLs; never infer a video from a title. */
    fun linkedVideos(item: CatalogItem): List<String> {
        val links = sequenceOf(item.url) + Regex("https?://[^\\s<>\\\"']+").findAll(body(item))
            .map { it.value.trimEnd('.',',',')',']',';') }
        return links.mapNotNull { url -> MediaLogic.youTubeVideoId(url)?.let { id ->
            "https://www.youtube.com/watch?v=" + id
        } }.distinct().take(20).toList()
    }
}

