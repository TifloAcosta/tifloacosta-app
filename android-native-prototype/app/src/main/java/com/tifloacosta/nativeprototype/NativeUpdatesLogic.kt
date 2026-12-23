package com.tifloacosta.nativeprototype

import java.time.Instant
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneOffset

internal data class NativeUpdateEntry(
    val kind: String,
    val item: CatalogItem,
    val published: Instant,
    val videoUrl: String = ""
) {
    val key: String get() = "$kind:${item.id}"
}

internal object NativeUpdatesLogic {
    private fun publication(item: CatalogItem): Instant? {
        val date = item.newsDate.ifBlank { item.publishedAt }.trim()
        return runCatching { Instant.parse(date) }.getOrNull()
            ?: runCatching { OffsetDateTime.parse(date).toInstant() }.getOrNull()
            ?: runCatching { LocalDate.parse(date).atStartOfDay().toInstant(ZoneOffset.UTC) }.getOrNull()
    }

    /** The same editorial selection as iOS: Spanish/English resources follow the app language,
     * other supported UI languages show both original editorial languages. No external news.
     * Only valid dated entries take a place in the three-item list.
     */
    fun latest(catalog: Catalog, language: String): List<NativeUpdateEntry> {
        val resources = catalog.resources.asSequence()
            .filter { it.isNew && (language !in setOf("es","en") || it.language.equals(language,true)) }
            .map(NativeResourceLogic::document)
            .filter { NativeOfflineResources.acceptedUrl(it.readerUrl) }
            .mapNotNull { item -> publication(item)?.let { NativeUpdateEntry("resource",item,it) } }
        val videos = catalog.videos.asSequence().mapNotNull { item ->
            val videoId = listOf(item.url,item.readerUrl).firstNotNullOfOrNull(MediaLogic::youTubeVideoId)
                ?: return@mapNotNull null
            publication(item)?.let { NativeUpdateEntry("video",item,it,"https://www.youtube.com/watch?v=$videoId") }
        }
        return (resources + videos)
            .filter { it.item.id.isNotBlank() && it.item.title.isNotBlank() }
            .sortedWith(compareByDescending<NativeUpdateEntry> { it.published }.thenBy { it.key })
            .distinctBy { it.key }
            .take(3).toList()
    }
}
