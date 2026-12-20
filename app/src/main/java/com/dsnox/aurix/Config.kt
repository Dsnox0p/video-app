package com.dsnox.aurix

/** All coin and ad values in one place. Ad unit IDs are set per build type in app/build.gradle. */
object Config {
    const val REWARD_COINS = 10
    const val BASIC_PRICE = 100
    const val ANIMATED_PRICE = 150
    const val AD_FREE_PRICE = 50
    const val AD_FREE_MINUTES = 30
    const val INTERSTITIAL_GAP_MS = 3 * 60_000L
    const val GAME_AD_GAP_MS = 90_000L

    const val APP_OPEN_GAP_MS = 30 * 60_000L
    const val APP_OPEN_MIN_AWAY_MS = 30_000L

    /** Link put into the share message. */
    const val SHARE_LINK = "https://github.com/Dsnox0p/video-app/releases"

    /** Turns on when the invite server is connected. Until then no invite rewards can be given. */
    const val INVITES_LIVE = true

    /** Public Firebase web keys (they only name the project; the data is protected by the Firestore rules). */
    /** Google's public test ad units. They are used by test builds and by the Test ads switch in About. */
    const val TEST_BANNER = "ca-app-pub-3940256099942544/6300978111"
    const val TEST_INTERSTITIAL = "ca-app-pub-3940256099942544/1033173712"
    const val TEST_REWARDED = "ca-app-pub-3940256099942544/5224354917"
    const val TEST_APP_OPEN = "ca-app-pub-3940256099942544/9257395921"

    const val FIREBASE_API_KEY = "AIzaSyBBFpMBnj1tpucDmonrBaaapFTcFUXUXj0"
    const val FIREBASE_PROJECT = "nova-player-9dcaa"

    /** Invite codes work only in the first days after installing. This is checked on the phone only. */
    const val NEW_USER_DAYS = 7L

    /** Fill these in to switch the buttons on About Us on. An empty link shows "not set yet". */
    const val TELEGRAM_URL = ""
    const val YOUTUBE_URL = ""
    const val INSTAGRAM_URL = ""
    const val DONATE_URL = ""
    const val WEBSITE_URL = ""
}
