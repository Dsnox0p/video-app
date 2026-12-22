package com.dsnox.aurix

import android.content.Context
import android.content.Intent
import java.security.SecureRandom

/**
 * Rules of the invite offer. A friend who joins with your code gives you [DAYS_PER_FRIEND] day of ad-free VIP,
 * up to [MAX_DAYS] days in all; the friend gets [JOINER_HOURS] hours. Giving the days needs the server
 * (see [Config.INVITES_LIVE]); until then this screen only shows the rules and your code.
 */
object Invite {
    const val DAYS_PER_FRIEND = 1
    const val MAX_DAYS = 365
    const val JOINER_HOURS = 12
    val milestones = listOf(1, 5, 10, 30, 100, 365)

    private const val LETTERS = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"

    /** VIP days a person has earned from [friends] invited friends. */
    fun days(friends: Int) = (friends.coerceAtLeast(0) * DAYS_PER_FRIEND).coerceAtMost(MAX_DAYS)

    fun newCode(random: SecureRandom = SecureRandom()) = (1..8).map { LETTERS[random.nextInt(LETTERS.length)] }.joinToString("")

    fun isCode(text: String) = text.length == 8 && text.all { it in LETTERS }

    /** This phone's invite code; made once and kept. */
    fun code(context: Context): String {
        val prefs = context.getSharedPreferences("invite", Context.MODE_PRIVATE)
        return prefs.getString("code", null) ?: newCode().also { prefs.edit().putString("code", it).apply() }
    }

    /** Forget this phone's code so that a new one is made (used when the server says it is taken). */
    fun reset(context: Context) {
        context.getSharedPreferences("invite", Context.MODE_PRIVATE).edit().remove("code").commit()
    }

    fun friends(context: Context) = context.getSharedPreferences("invite", Context.MODE_PRIVATE).getInt("friends", 0)

    /** Opens the share sheet with this app's own APK, the invite code and the download link. */
    fun shareApp(activity: android.app.Activity) {
        val code = code(activity)
        val text = shareText(code, Remote.shareLink(activity))
        val send = Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_TEXT, text)
        val uri = runCatching {
            val dir = java.io.File(activity.cacheDir, "share").apply { mkdirs() }
            val copy = java.io.File(dir, "Nova-Player.apk")
            java.io.File(activity.applicationInfo.sourceDir).copyTo(copy, overwrite = true)
            androidx.core.content.FileProvider.getUriForFile(activity, "${activity.packageName}.share", copy)
        }.getOrNull()
        if (uri != null) {
            send.setType("application/vnd.android.package-archive").putExtra(Intent.EXTRA_STREAM, uri)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        } else {
            send.setType("text/plain")
        }
        activity.startActivity(Intent.createChooser(send, "Invite friends"))
    }

    fun shareText(code: String, link: String = Config.SHARE_LINK) = "Nova Player is a free video and music player with a private folder.\n" +
        "Join with my invite code $code: you get $JOINER_HOURS hours of free ad-free VIP, and I get 1 day.\n" +
        "Download: $link"
}
