package com.dsnox.aurix

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.net.Uri
import org.json.JSONObject

/** Links, update notice and message that the admin panel can change without a new download. */
object Remote {
    class Update(val version: Int, val url: String, val message: String, val force: Boolean)

    private const val EVERY_MS = 30 * 60_000L
    private var showing = false

    private fun prefs(context: Context) = context.getSharedPreferences("remote", Context.MODE_PRIVATE)

    /** Reads the Firestore document `config/app` into a flat map of text values. */
    fun parse(body: String): Map<String, String> {
        val fields = runCatching { JSONObject(body).optJSONObject("fields") }.getOrNull() ?: return emptyMap()
        val out = HashMap<String, String>()
        for (key in fields.keys()) {
            val v = fields.optJSONObject(key) ?: continue
            val text = when {
                v.has("stringValue") -> v.getString("stringValue")
                v.has("integerValue") -> v.get("integerValue").toString()
                v.has("booleanValue") -> v.getBoolean("booleanValue").toString()
                else -> continue
            }
            out[key] = text
        }
        return out
    }

    /** Only web links are ever opened. */
    fun isWeb(url: String) = url.startsWith("https://") || url.startsWith("http://")

    /** Runs on the background worker. */
    fun refresh(context: Context) {
        val p = prefs(context)
        if (System.currentTimeMillis() - p.getLong("at", 0) < EVERY_MS) return
        val r = Backend.fetchConfig() ?: return
        p.edit().putString("json", JSONObject(parse(r)).toString()).putLong("at", System.currentTimeMillis()).apply()
    }

    fun value(context: Context, key: String): String =
        runCatching { JSONObject(prefs(context).getString("json", "{}")!!).optString(key, "") }.getOrDefault("")

    /** The link set in the admin panel, or the built-in one. */
    fun link(context: Context, key: String, fallback: String): String =
        value(context, key).trim().takeIf { isWeb(it) } ?: fallback

    fun shareLink(context: Context) = link(context, "shareLink", Config.SHARE_LINK)

    fun update(context: Context): Update? {
        val version = value(context, "updateVersion").toIntOrNull() ?: return null
        if (version <= BuildConfig.VERSION_CODE) return null
        val url = value(context, "updateUrl").trim()
        if (!isWeb(url)) return null
        return Update(version, url, value(context, "updateMessage"), value(context, "updateForce") == "true")
    }

    /** Shows an update or a message from the admin, at most once per change. */
    fun announce(activity: Activity) {
        if (showing || activity.isFinishing || activity.isDestroyed) return
        val p = prefs(activity)
        val update = update(activity)
        if (update != null && (update.force || p.getInt("skipped", 0) < update.version)) {
            showing = true
            val dialog = AlertDialog.Builder(activity).setTitle(I18n.tr("Update available"))
                .setMessage(update.message.ifBlank { "A new version of Nova Player is ready." })
                .setCancelable(!update.force)
                .setPositiveButton(I18n.tr("Update")) { _, _ ->
                    runCatching { activity.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(update.url))) }
                }
            if (!update.force) dialog.setNegativeButton(I18n.tr("Later")) { _, _ -> p.edit().putInt("skipped", update.version).apply() }
            dialog.setOnDismissListener { showing = false }.show()
            return
        }
        val notice = value(activity, "notice").trim()
        if (notice.isNotEmpty() && p.getString("seenNotice", "") != notice) {
            showing = true
            p.edit().putString("seenNotice", notice).apply()
            AlertDialog.Builder(activity).setMessage(notice).setPositiveButton(I18n.tr("OK"), null)
                .setOnDismissListener { showing = false }.show()
        }
    }
}
