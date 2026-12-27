package com.tifloacosta.nativeprototype

import java.text.Collator
import java.util.Locale

/** Explicit metadata governs resource browsing; neither searches nor labels fabricate missing years. */
internal object NativeResourceLogic {
    fun document(item: CatalogItem): CatalogItem {
        val url = listOf(item.readerUrl, item.url).firstOrNull(NativeOfflineResources::acceptedUrl).orEmpty()
        return item.copy(readerUrl = url)
    }

    fun scope(items: List<CatalogItem>, selectedLanguage: String, appLanguage: String,
              savedOnly: Boolean, saved: Set<String>): List<CatalogItem> =
        NativeEditorialNewsLogic.languageScope(items, selectedLanguage, appLanguage)
            .map(::document).filter { !savedOnly || it.readerUrl in saved }.distinctBy { it.id }

    fun sorted(items: List<CatalogItem>, language: String): List<CatalogItem> {
        val collator = Collator.getInstance(Locale.forLanguageTag(language))
        return items.sortedWith { a,b ->
            collator.compare(a.title,b.title).takeIf { it != 0 } ?: a.id.compareTo(b.id)
        }
    }

    // Length-prefixed segments keep e.g. ["a/b"] distinct from ["a", "b"].
    fun folderStateKey(category: String, path: List<String>): String =
        (listOf(category) + path).joinToString("") { part -> "${part.length}:$part" }

    fun descendants(items: List<CatalogItem>, path: List<String>): List<CatalogItem> =
        items.filter { it.folderPath.take(path.size) == path }

    /** At the root a query searches all categories; in a folder it searches descendants. */
    fun search(tree: List<CatalogItem>, category: String, path: List<String>, query: String,
               language: String): List<CatalogItem> {
        val scoped = if (path.isEmpty()) tree else descendants(tree.filter { it.category == category },path)
        return sorted(scoped.filter { CatalogLogic.matchesQuery(it,query) },language)
    }

    fun visibleDocuments(tree: List<CatalogItem>, path: List<String>, language: String): List<CatalogItem> {
        val docs = CatalogLogic.resourceDocuments(tree,path)
        return if(path.firstOrNull()?.matches(Regex("20[0-9]{2}")) == true &&
            docs.all { it.category in setOf("Píldoras","Pills") }) docs else sorted(docs,language)
    }
}

