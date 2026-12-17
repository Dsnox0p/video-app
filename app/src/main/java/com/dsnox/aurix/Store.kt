package com.dsnox.aurix

import android.content.Context

/** Resume positions and watch history, stored only on this phone. */
class Store(context: Context) {
    private val lists = context.getSharedPreferences("video_playlists", Context.MODE_PRIVATE)

    fun names() = lists.all.keys.sortedBy { it.lowercase() }
    fun tracks(name: String): List<String> = (lists.getString(name, "") ?: "").split('\n').filter { it.isNotEmpty() }
    fun saveList(name: String, uris: List<String>) = lists.edit().putString(name, uris.joinToString("\n")).apply()
    fun deleteList(name: String) = lists.edit().remove(name).apply()

    private val marks = context.getSharedPreferences("bookmarks", Context.MODE_PRIVATE)

    fun bookmarks(uri: String): List<Long> =
        (marks.getString(uri, "") ?: "").split(',').mapNotNull { it.toLongOrNull() }.sorted()
    fun saveBookmarks(uri: String, list: List<Long>) {
        if (list.isEmpty()) marks.edit().remove(uri).apply()
        else marks.edit().putString(uri, list.distinct().sorted().joinToString(",")).apply()
    }

    /** Favourites are an ordinary playlist, so they show up in the Playlist tab. */
    fun isFavorite(uri: String) = uri in tracks("Favorites")
    fun toggleFavorite(uri: String): Boolean {
        val now = tracks("Favorites")
        return if (uri in now) {
            if (now.size == 1) deleteList("Favorites") else saveList("Favorites", now - uri)
            false
        } else {
            saveList("Favorites", now + uri)
            true
        }
    }

    private val positions = context.getSharedPreferences("positions", Context.MODE_PRIVATE)
    private val history = context.getSharedPreferences("history", Context.MODE_PRIVATE)

    fun position(uri: String) = positions.getLong(uri, 0)
    fun savePosition(uri: String, ms: Long) = positions.edit().putLong(uri, ms).apply()
    fun watched(uri: String) = history.edit().putLong(uri, System.currentTimeMillis()).apply()
    fun history(): Map<String, Long> = history.all.mapValues { it.value as Long }
    fun clearHistory() {
        history.edit().clear().apply()
        positions.edit().clear().apply()
    }
}
