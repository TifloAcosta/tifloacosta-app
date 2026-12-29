package com.tifloacosta.nativeprototype

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/** Stores only user-defined criteria, never track files or membership snapshots. */
internal object NativeMusicSmartFolderStore {
    private fun prefs(c: Context) = c.getSharedPreferences("native-music-smart-folders-v1", Context.MODE_PRIVATE)
    @Synchronized fun read(c: Context): List<NativeMusicSmartFolder> {
        val raw = prefs(c).getString("folders","[]") ?: error("missing smart folders")
        require(raw.length <= 1_000_000)
        val array = JSONArray(raw)
        require(array.length() <= NativeMusicSmartFolders.LIMIT)
        val folders = (0 until array.length()).map { index ->
            val item = array.getJSONObject(index)
            val id = item.getString("id")
            require(UUID.fromString(id).toString() == id)
            val rule = NativeMusicSmartRule.valueOf(item.getString("rule"))
            val name = item.getString("name")
            val value = item.getString("value")
            require(NativeMusicSmartFolders.valid(name,rule,value))
            NativeMusicSmartFolder(id,name,rule,value)
        }
        require(folders.map { it.id }.distinct().size == folders.size)
        return folders
    }

    private fun save(c: Context, folders: List<NativeMusicSmartFolder>) {
        val entries = JSONArray()
        folders.forEach { folder -> entries.put(JSONObject().put("id",folder.id).put("name",folder.name)
            .put("rule",folder.rule.name).put("value",folder.value)) }
        check(prefs(c).edit().putString("folders",entries.toString()).commit())
    }

    @Synchronized fun add(c: Context, name: String, rule: NativeMusicSmartRule, value: String) {
        val old = read(c)
        require(old.size < NativeMusicSmartFolders.LIMIT)
        save(c,old + NativeMusicSmartFolders.create(name,rule,value))
    }

    @Synchronized fun remove(c: Context, id: String) {
        val old = read(c)
        require(old.any { it.id == id })
        save(c,old.filterNot { it.id == id })
    }
}
