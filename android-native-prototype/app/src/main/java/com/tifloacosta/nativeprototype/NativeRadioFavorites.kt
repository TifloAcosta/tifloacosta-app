package com.tifloacosta.nativeprototype

import android.content.SharedPreferences
import android.net.Uri
import org.json.JSONArray
import org.json.JSONObject

internal object NativeRadioFavorites {
    fun load(prefs: SharedPreferences): List<NativeRadioStation> = runCatching {
        val array = JSONArray(prefs.getString("favorites", "[]"))
        buildList {
            for (i in 0 until array.length()) {
                val row = array.optJSONObject(i) ?: continue
                val id = row.optString("id")
                val name = row.optString("name")
                val url = row.optString("url")
                if (id.isNotBlank() && name.isNotBlank() && Uri.parse(url).scheme == "https" && !Uri.parse(url).host.isNullOrBlank())
                    add(NativeRadioStation(id, name, url, row.optString("country"), row.optString("language")))
            }
        }.distinctBy { it.id }
    }.getOrDefault(emptyList())

    fun save(prefs: SharedPreferences, stations: List<NativeRadioStation>): Boolean {
        val array = JSONArray()
        stations.distinctBy { it.id }.forEach { station ->
            array.put(JSONObject().put("id", station.id).put("name", station.name)
                .put("url", station.url).put("country", station.country).put("language", station.language))
        }
        return prefs.edit().putString("favorites", array.toString()).commit()
    }
}
