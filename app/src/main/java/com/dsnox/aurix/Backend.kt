package com.dsnox.aurix

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.Executors

/**
 * Talks to our Firebase project over plain HTTPS (no Firebase SDK). It sends only what the privacy policy lists:
 * a random anonymous ID, app version, language, last-seen time, an ad counter and invite codes.
 * Every call here must run on [background]; none of it may ever block a screen.
 */
object Backend {
    private const val SIGN_UP = "https://identitytoolkit.googleapis.com/v1/accounts:signUp"
    private const val REFRESH = "https://securetoken.googleapis.com/v1/token"
    private const val DAY = 24 * 60 * 60_000L

    private val root get() = "projects/${Config.FIREBASE_PROJECT}/databases/(default)/documents"
    private val docs get() = "https://firestore.googleapis.com/v1/$root"
    private val worker = Executors.newSingleThreadExecutor()

    val enabled get() = Config.FIREBASE_API_KEY.isNotEmpty() && Config.FIREBASE_PROJECT.isNotEmpty()

    class Reply(val code: Int, val body: String) {
        val ok get() = code in 200..299
        fun json(): JSONObject? = runCatching { JSONObject(body) }.getOrNull()
    }

    private class Session(val uid: String, val token: String)

    fun background(block: () -> Unit) {
        worker.execute { runCatching(block) }
    }

    private fun prefs(context: Context) = context.getSharedPreferences("backend", Context.MODE_PRIVATE)

    private fun http(method: String, url: String, body: String? = null, token: String? = null, form: Boolean = false): Reply {
        val connection = URL(url).openConnection() as HttpURLConnection
        return try {
            connection.connectTimeout = 10_000
            connection.readTimeout = 15_000
            connection.requestMethod = method
            if (token != null) connection.setRequestProperty("Authorization", "Bearer $token")
            if (body != null) {
                connection.doOutput = true
                connection.setRequestProperty("Content-Type",
                    if (form) "application/x-www-form-urlencoded" else "application/json")
                connection.outputStream.use { it.write(body.toByteArray()) }
            }
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            Reply(code, stream?.bufferedReader()?.use { it.readText() } ?: "")
        } catch (e: IOException) {
            Reply(0, e.message ?: "")
        } finally {
            connection.disconnect()
        }
    }

    // ---- Firestore value helpers -------------------------------------------------------------

    private fun text(value: String) = JSONObject().put("stringValue", value)
    private fun number(value: Long) = JSONObject().put("integerValue", value.toString())
    private fun time(ms: Long) = JSONObject().put("timestampValue", iso(ms))

    fun iso(ms: Long): String = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US)
        .apply { timeZone = TimeZone.getTimeZone("UTC") }.format(Date(ms))

    private fun stringField(doc: JSONObject?, name: String) =
        doc?.optJSONObject("fields")?.optJSONObject(name)?.optString("stringValue")?.takeIf { it.isNotEmpty() }

    /** The public settings document (links, update, notice). Null when it does not exist yet or there is no network. */
    fun fetchConfig(): String? {
        val r = http("GET", "$docs/config/app?key=${Config.FIREBASE_API_KEY}")
        return if (r.ok) r.body else null
    }

    // ---- Anonymous sign-in --------------------------------------------------------------------

    @Synchronized
    private fun session(context: Context): Session? {
        val p = prefs(context)
        val now = System.currentTimeMillis()
        val uid = p.getString("uid", null)
        val token = p.getString("idToken", null)
        if (uid != null && token != null && p.getLong("expires", 0) - now > 60_000) return Session(uid, token)

        fun keep(newUid: String, id: String, refresh: String, seconds: Long): Session {
            val changed = newUid != uid
            p.edit().putString("uid", newUid).putString("idToken", id).putString("refresh", refresh)
                .putLong("expires", now + seconds * 1000).apply {
                    if (changed) putBoolean("registered", false).putBoolean("codeDone", false)
                }.apply()
            return Session(newUid, id)
        }

        val refresh = p.getString("refresh", null)
        if (refresh != null) {
            val r = http("POST", "$REFRESH?key=${Config.FIREBASE_API_KEY}",
                "grant_type=refresh_token&refresh_token=${URLEncoder.encode(refresh, "UTF-8")}", form = true)
            val j = r.json()
            if (r.ok && j != null) return keep(j.getString("user_id"), j.getString("id_token"),
                j.getString("refresh_token"), j.optString("expires_in", "3600").toLongOrNull() ?: 3600)
            if (r.code != 400) return null // no network or a server problem: try again later
            p.edit().remove("refresh").remove("idToken").apply() // the account is gone: make a new one
        }
        val r = http("POST", "$SIGN_UP?key=${Config.FIREBASE_API_KEY}", "{\"returnSecureToken\":true}")
        val j = r.json()
        if (!r.ok || j == null) return null
        return keep(j.getString("localId"), j.getString("idToken"), j.getString("refreshToken"),
            j.optString("expiresIn", "3600").toLongOrNull() ?: 3600)
    }

    // ---- Presence, ads counter ------------------------------------------------------------------

    /** Counts one ad that was actually shown. The server keeps the largest number it has seen. */
    fun adShown(context: Context) {
        val p = prefs(context.applicationContext)
        synchronized(this) { p.edit().putLong("ads", p.getLong("ads", 0) + 1).apply() }
    }

    /** Called when the app comes to the front and every few minutes while it stays there. */
    fun beat(context: Context) {
        if (!enabled) return
        val app = context.applicationContext
        background {
            Remote.refresh(app)
            val s = session(app) ?: return@background
            if (registerCode(app, s)) heartbeat(app, s)
            sync(app, s)
        }
    }

    private fun heartbeat(context: Context, s: Session) {
        val p = prefs(context)
        val now = System.currentTimeMillis()
        val fields = JSONObject()
            .put("lastSeen", time(now))
            .put("version", number(BuildConfig.VERSION_CODE.toLong()))
            .put("lang", text(Locale.getDefault().language.take(8)))
            .put("ads", number(p.getLong("ads", 0)))
            .put("code", text(Invite.code(context)))
        if (!p.getBoolean("registered", false)) fields.put("created", time(now))
        p.getString("refBy", null)?.let { fields.put("refBy", text(it)) }
        val write = JSONObject()
            .put("update", JSONObject().put("name", "$root/users/${s.uid}").put("fields", fields))
            .put("updateMask", JSONObject().put("fieldPaths", JSONArray(fields.keys().asSequence().toList())))
        val r = http("POST", "$docs:commit", JSONObject().put("writes", JSONArray().put(write)).toString(), s.token)
        if (r.ok) p.edit().putBoolean("registered", true).apply()
    }

    // ---- Invites --------------------------------------------------------------------------------

    /** Makes this phone's invite code known to the server (once). */
    private fun registerCode(context: Context, s: Session): Boolean {
        val p = prefs(context)
        if (p.getBoolean("codeDone", false)) return true
        repeat(3) {
            val code = Invite.code(context)
            val fields = JSONObject().put("owner", text(s.uid)).put("created", time(System.currentTimeMillis()))
            val r = http("POST", "$docs/codes?documentId=$code", JSONObject().put("fields", fields).toString(), s.token)
            if (r.ok) return p.edit().putBoolean("codeDone", true).commit()
            if (r.code != 409) return false
            val g = http("GET", "$docs/codes/$code", token = s.token)
            if (!g.ok) return false
            if (stringField(g.json(), "owner") == s.uid) return p.edit().putBoolean("codeDone", true).commit()
            Invite.reset(context) // somebody else already has this code: take a new one
        }
        return false
    }

    private fun countFriends(s: Session): Int? {
        val query = JSONObject().put("structuredAggregationQuery", JSONObject()
            .put("structuredQuery", JSONObject()
                .put("from", JSONArray().put(JSONObject().put("collectionId", "redeems")))
                .put("where", JSONObject().put("fieldFilter", JSONObject()
                    .put("field", JSONObject().put("fieldPath", "owner"))
                    .put("op", "EQUAL").put("value", text(s.uid)))))
            .put("aggregations", JSONArray().put(JSONObject().put("alias", "n").put("count", JSONObject()))))
        val r = http("POST", "$docs:runAggregationQuery", query.toString(), s.token)
        if (!r.ok) return null
        return runCatching {
            JSONArray(r.body).getJSONObject(0).getJSONObject("result").getJSONObject("aggregateFields")
                .getJSONObject("n").getString("integerValue").toInt()
        }.getOrNull()
    }

    /** Gives the VIP days that friends have earned and that were not given yet. Never gives the same day twice. */
    private fun sync(context: Context, s: Session) {
        if (!Config.INVITES_LIVE) return
        val friends = countFriends(s) ?: return
        val invite = context.getSharedPreferences("invite", Context.MODE_PRIVATE)
        val earned = Invite.days(friends)
        val given = invite.getInt("granted", 0)
        invite.edit().putInt("friends", friends).commit()
        if (earned > given) {
            invite.edit().putInt("granted", earned).commit()
            Wallet(context).grantAdFree((earned - given) * DAY)
        }
    }

    /** Refreshes the friend count and VIP days now (the Invite screen). Returns true when the server answered. */
    fun syncNow(context: Context): Boolean {
        val app = context.applicationContext
        val s = session(app) ?: return false
        if (!registerCode(app, s)) return false
        sync(app, s)
        return true
    }

    /** A friend enters a code. Returns whether it worked and the message to show. */
    fun redeem(context: Context, code: String): Pair<Boolean, String> {
        val app = context.applicationContext
        val s = session(app) ?: return false to "No internet. Please try again."
        val g = http("GET", "$docs/codes/$code", token = s.token)
        if (g.code == 404) return false to "This code does not exist."
        if (!g.ok) return false to "Could not check the code. Please try again."
        val owner = stringField(g.json(), "owner")
        if (owner == null || owner == s.uid) return false to "You cannot use your own code."
        val fields = JSONObject().put("code", text(code)).put("owner", text(owner)).put("at", time(System.currentTimeMillis()))
        val r = http("POST", "$docs/redeems?documentId=${s.uid}", JSONObject().put("fields", fields).toString(), s.token)
        val p = prefs(app)
        var sameCode = r.ok
        if (r.code == 409) {
            val mine = http("GET", "$docs/redeems/${s.uid}", token = s.token)
            sameCode = mine.ok && stringField(mine.json(), "code") == code
            if (!sameCode) return false to "You have already used a code."
        }
        if (!sameCode) return false to "Could not use the code. Please try again."
        p.edit().putString("refBy", code).commit()
        if (!p.getBoolean("joinerGranted", false)) {
            p.edit().putBoolean("joinerGranted", true).commit()
            Wallet(app).grantAdFree(Invite.JOINER_HOURS * 60 * 60_000L)
        }
        return true to "Done! You got ${Invite.JOINER_HOURS} hours of ad-free VIP."
    }
}
