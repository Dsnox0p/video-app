package com.dsnox.aurix

import android.content.Context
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

    fun shareText(code: String, link: String = Config.SHARE_LINK) = "Nova Player is a free video and music player with a private folder.\n" +
        "Join with my invite code $code: you get $JOINER_HOURS hours of free ad-free VIP, and I get 1 day.\n" +
        "Download: $link"
}
