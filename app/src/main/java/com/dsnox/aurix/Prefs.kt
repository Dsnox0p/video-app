package com.dsnox.aurix

import android.content.Context

/** All user settings. */
class Prefs(context: Context) {
    private val p = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    fun on(key: String, default: Boolean = true) = p.getBoolean(key, default)
    fun set(key: String, value: Boolean) = p.edit().putBoolean(key, value).apply()
    fun number(key: String, default: Int) = p.getInt(key, default)
    fun set(key: String, value: Int) = p.edit().putInt(key, value).apply()
    fun hidden(kind: String): Set<String> = p.getStringSet("hidden_$kind", emptySet()) ?: emptySet()
    fun setHidden(kind: String, folders: Set<String>) = p.edit().putStringSet("hidden_$kind", folders.toSet()).apply()
}
