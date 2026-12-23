package com.tifloacosta.nativeprototype

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException

/** Private, bounded reading activity. Persist references, not a second copy of article bodies. */
internal class NativeEditorialNewsReadingStore(context: Context, kind: String = "news") {
    private val preferences = context.getSharedPreferences(when (kind) {
        "news" -> "native-editorial-news-activity-v1"
        "resource" -> "native-resource-reading-activity-v1"
        else -> error("Unsupported reading activity")
    },Context.MODE_PRIVATE)
    companion object {
        private val lock = Any()
        private const val LIMIT = 200
        private const val LATER = "later"
        private const val HISTORY = "history"
    }

    private fun read(key: String): List<CatalogItem> {
        val array = JSONArray(preferences.getString(key,"[]") ?: "[]")
        return (0 until minOf(array.length(),LIMIT)).mapNotNull { index ->
            val row = array.optJSONObject(index) ?: return@mapNotNull null
            val id = row.optString("id")
            val title = row.optString("title")
            if(id.isBlank() || title.isBlank()) null else CatalogItem(id,title,row.optString("lang"),"",
                emptyList(),"",row.optString("url"),readerUrl=row.optString("readerUrl").takeIf(NativeOfflineResources::acceptedUrl).orEmpty(),sourceName=row.optString("source"),publishedAt=row.optString("published"))
        }.distinctBy { it.id }
    }
    fun later(): List<CatalogItem> = synchronized(lock) { read(LATER) }
    fun history(): List<CatalogItem> = synchronized(lock) { read(HISTORY) }
    private fun write(key: String, items: List<CatalogItem>) {
        val payload = JSONArray()
        items.filter { it.id.isNotBlank() && it.title.isNotBlank() }.distinctBy { it.id }.take(LIMIT).forEach {
            payload.put(JSONObject().put("id",it.id.take(500)).put("title",it.title.take(500))
                .put("lang",it.language.take(20)).put("source",it.sourceName.take(300))
                .put("published",it.publishedAt.take(80))
                .put("url",it.url.take(4000).takeIf(MediaLogic::validWebUrl).orEmpty())
                .put("readerUrl",it.readerUrl.take(4000).takeIf(NativeOfflineResources::acceptedUrl).orEmpty()))
        }
        if(!preferences.edit().putString(key,payload.toString()).commit()) throw IOException("Reading activity was not saved")
    }
    fun toggleLater(item: CatalogItem): Boolean = synchronized(lock) {
        val old = read(LATER)
        val add = old.none { it.id == item.id }
        // Never silently evict an existing read-later item when the limit is reached.
        if(add && old.size >= LIMIT) throw IOException("Reading list is full")
        write(LATER,if(add) listOf(item)+old else old.filterNot { it.id == item.id })
        add
    }
    fun opened(item: CatalogItem) = synchronized(lock) {
        if(item.id.isNotBlank()) write(HISTORY,listOf(item)+read(HISTORY).filterNot { it.id==item.id })
    }
    fun removeHistory(id: String) = synchronized(lock) { write(HISTORY,read(HISTORY).filterNot { it.id==id }) }
    fun clearHistory() = synchronized(lock) { write(HISTORY,emptyList()) }
}
