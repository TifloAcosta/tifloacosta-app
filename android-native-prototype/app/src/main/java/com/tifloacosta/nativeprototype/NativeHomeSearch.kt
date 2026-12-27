package com.tifloacosta.nativeprototype

import java.text.Collator
import java.text.Normalizer
import java.util.Locale

/** Global catalogue search: keep Android's full multilingual catalogue, but
 * present results in the same kind order and relevance order as iOS. */
internal object NativeHomeSearch {
    data class Group(val kind: String, val items: List<CatalogItem>)

    fun submittedQuery(value: String): String? =
        value.take(160).trim().takeIf { it.isNotEmpty() }

    private fun normalize(value: String): String =
        Normalizer.normalize(value, Normalizer.Form.NFD)
            .replace(Regex("\\p{M}+"), "").lowercase(Locale.ROOT)

    fun groups(catalog: Catalog, raw: String, preferredLanguage: String): List<Group> {
        val query = submittedQuery(raw) ?: return emptyList()
        val normalized = normalize(query)
        val collator = Collator.getInstance(Locale.forLanguageTag(preferredLanguage))
        fun score(item: CatalogItem): Int {
            val title = normalize(item.title)
            return when {
                title == normalized -> 0
                title.startsWith(normalized) -> 1
                else -> 2
            }
        }
        val comparator = compareBy<CatalogItem> { score(it) }
            .thenBy { it.language != preferredLanguage }
            .thenComparator { a, b -> collator.compare(a.title, b.title) }
            .thenBy { it.id }
        return listOf("resource" to catalog.resources, "video" to catalog.videos, "news" to catalog.news)
            .map { (kind, items) ->
                Group(kind, items.filter { item ->
                    val searchable = if (kind == "resource") item
                        else item.copy(searchText = item.searchText + " " + item.body)
                    CatalogLogic.matchesQuery(searchable, query)
                }.sortedWith(comparator))
            }.filter { it.items.isNotEmpty() }
    }
}
