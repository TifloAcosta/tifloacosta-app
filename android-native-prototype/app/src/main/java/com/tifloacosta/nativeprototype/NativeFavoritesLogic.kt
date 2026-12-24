package com.tifloacosta.nativeprototype

import org.json.JSONArray
import org.json.JSONObject
import java.text.Collator
import java.util.Locale

internal data class NativeFavoriteEntry(val kind: String, val item: CatalogItem) {
    val ref get()=kind to item.id
    val key get()="$kind:${item.id}"
}

internal data class NativeFavoriteSelection(val entries: List<NativeFavoriteEntry>, val missingCount: Int)

/** The persisted Android identity remains kind + id, including migrated WebView favorites.
 * Resolve, rather than rewrite, those references. An unavailable catalogue never deletes them. */
internal object NativeFavoritesLogic {
    val kinds=setOf("resource","news","video")
    fun valid(kind: String,id: String)=kind in kinds && id.isNotBlank()

    fun resolve(catalog: Catalog, refs: List<Pair<String,String>>, language: String): NativeFavoriteSelection {
        val wanted=refs.filter { valid(it.first,it.second) }.toSet()
        val collator=Collator.getInstance(Locale.forLanguageTag(language))
        val entries=(catalog.resources.map { NativeFavoriteEntry("resource",it) } +
            catalog.news.map { NativeFavoriteEntry("news",it) } +
            catalog.videos.map { NativeFavoriteEntry("video",it) })
            .filter { it.ref in wanted && it.item.title.isNotBlank() }
            // Existing Android IDs are not language scoped. In case of a duplicate,
            // prefer the interface language and then a stable catalogue-independent order.
            .groupBy { it.ref }.values.map { group ->
                group.sortedWith(compareByDescending<NativeFavoriteEntry> { it.item.language.equals(language,true) }
                    .thenBy { it.item.language }.thenBy { it.item.title }.thenBy { it.item.url }
                    .thenBy { it.item.readerUrl }).first()
            }.sortedWith { a,b ->
                collator.compare(a.item.title,b.item.title).takeIf { it!=0 } ?: a.key.compareTo(b.key)
            }
        return NativeFavoriteSelection(entries,wanted.size-entries.size)
    }

    fun videoUrl(item: CatalogItem): String? {
        val id=listOf(item.url,item.readerUrl).firstNotNullOfOrNull(MediaLogic::youTubeVideoId)
            ?: item.id.takeIf { it.matches(Regex("[A-Za-z0-9_-]{11}")) }
            ?: return null
        return "https://www.youtube.com/watch?v=$id"
    }
}


/** Preserve the on-disk v1 schema and unknown rows, without treating corrupt JSON as an empty list. */
internal object NativeFavoritePayload {
    private fun ref(row: JSONObject?): Pair<String,String>? {
        val kind=row?.optString("kind").orEmpty()
        val id=row?.optString("id").orEmpty()
        return if(NativeFavoritesLogic.valid(kind,id)) kind to id else null
    }
    fun references(raw: String): List<Pair<String,String>> {
        val rows=JSONArray(raw)
        return (0 until rows.length()).mapNotNull { ref(rows.optJSONObject(it)) }.distinct()
    }
    fun set(raw: String,kind: String,id: String,active: Boolean): String {
        require(NativeFavoritesLogic.valid(kind,id))
        val rows=JSONArray(raw)
        val target=kind to id
        val exists=(0 until rows.length()).any { ref(rows.optJSONObject(it))==target }
        if(exists==active) return raw
        val payload=JSONArray()
        for(i in 0 until rows.length()) {
            if(active || ref(rows.optJSONObject(i))!=target) payload.put(rows.get(i))
        }
        if(active) payload.put(JSONObject().put("kind",kind).put("id",id))
        return payload.toString()
    }
}
