package com.dsnox.aurix

import android.content.Context
import org.json.JSONArray

/** Custom playlists and recently played tracks, stored only on this phone. */
class MusicStore(context: Context) {
    private val prefs = context.getSharedPreferences("music", Context.MODE_PRIVATE)
    private val lists = context.getSharedPreferences("playlists", Context.MODE_PRIVATE)

    private fun read(json: String?): List<String> {
        val array = JSONArray(json ?: "[]")
        return (0 until array.length()).map { array.getString(it) }
    }

    fun recent() = read(prefs.getString("recent", null))
    fun played(uri: String) =
        prefs.edit().putString("recent", JSONArray(Logic.pushRecent(recent(), uri, 50)).toString()).apply()

    fun names() = lists.all.keys.sortedBy { it.lowercase() }
    fun tracks(name: String) = read(lists.getString(name, null))
    fun save(name: String, uris: List<String>) = lists.edit().putString(name, JSONArray(uris).toString()).apply()
    fun delete(name: String) = lists.edit().remove(name).apply()
}
