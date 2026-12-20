package com.dsnox.aurix

import android.app.Activity
import android.os.SystemClock
import android.widget.FrameLayout
import android.widget.Toast
import com.google.android.gms.ads.AdError
import com.google.android.gms.ads.AdListener
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.AdSize
import com.google.android.gms.ads.AdView
import com.google.android.gms.ads.FullScreenContentCallback
import com.google.android.gms.ads.LoadAdError
import com.google.android.gms.ads.appopen.AppOpenAd
import com.google.android.gms.ads.interstitial.InterstitialAd
import com.google.android.gms.ads.interstitial.InterstitialAdLoadCallback
import com.google.android.gms.ads.rewarded.RewardedAd
import com.google.android.gms.ads.rewarded.RewardedAdLoadCallback

/** All advertising goes through here. Vault screens never call it. No app data is sent in ad requests. */
object Ads {
    private var interstitial: InterstitialAd? = null
    private var loadingRewarded = false
    private var lastShown = SystemClock.elapsedRealtime()
    var videoWatched = false

    /** Set once the ads SDK has finished starting. Loading earlier can stall the screen. */
    @Volatile var ready = false

    /** Tests switch ads off so that no full-screen ad can cover a screen under test. */
    @Volatile var enabled = true

    private var appOpen: AppOpenAd? = null
    private var appOpenLoaded = 0L
    private var appOpenShown = -Config.APP_OPEN_GAP_MS
    private var loadingAppOpen = false
    private var opening: java.lang.ref.WeakReference<Activity>? = null
    private var openingDeadline = 0L

    /**
     * Test builds always use Google's test ads. In a release build the owner can switch to test ads
     * (About → tap the version 7 times), so that a real ad is never tapped by mistake on their own phone.
     */
    @Volatile var testAds = BuildConfig.DEBUG

    fun loadSetting(context: android.content.Context) {
        testAds = BuildConfig.DEBUG || context.getSharedPreferences("ads", android.content.Context.MODE_PRIVATE)
            .getBoolean("test", false)
    }

    fun toggleTestAds(context: android.content.Context): Boolean {
        val now = !testAds
        context.getSharedPreferences("ads", android.content.Context.MODE_PRIVATE).edit().putBoolean("test", now).apply()
        testAds = now || BuildConfig.DEBUG
        return testAds
    }

    private val bannerId get() = if (testAds) Config.TEST_BANNER else BuildConfig.BANNER_ID
    private val interstitialId get() = if (testAds) Config.TEST_INTERSTITIAL else BuildConfig.INTERSTITIAL_ID
    private val rewardedId get() = if (testAds) Config.TEST_REWARDED else BuildConfig.REWARDED_ID
    private val appOpenId get() = if (testAds) Config.TEST_APP_OPEN else BuildConfig.APP_OPEN_ID

    private fun request() = AdRequest.Builder().build()

    /** The ads SDK finished starting: finish a cold-start ad that was waiting for it. */
    fun sdkReady() {
        ready = true
        opening?.get()?.let { appOpen(it, 0, true) }
    }

    private fun resumed(activity: Activity) = !activity.isFinishing && !activity.isDestroyed &&
        (activity as? androidx.activity.ComponentActivity)?.lifecycle?.currentState
            ?.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED) == true

    private fun showAppOpen(activity: Activity, ad: AppOpenAd) {
        val now = SystemClock.elapsedRealtime()
        appOpen = null
        appOpenShown = now
        lastShown = now // do not follow it with an interstitial
        opening = null
        ad.fullScreenContentCallback = counter(activity)
        ad.show(activity)
    }

    private fun counter(activity: Activity) = object : FullScreenContentCallback() {
        override fun onAdImpression() = Backend.adShown(activity)
    }

    /**
     * Called when the app opens (cold) or comes back to one of the four main screens.
     * A cold start waits up to 6 seconds for the ad; after that the app is simply used without it.
     */
    fun appOpen(activity: Activity, away: Long, cold: Boolean = false) {
        if (!enabled || Wallet(activity).adFreeLeft() > 0) return
        val now = SystemClock.elapsedRealtime()
        if (cold) {
            opening = java.lang.ref.WeakReference(activity)
            openingDeadline = now + 6_000
        }
        if (!ready) return
        val ad = appOpen
        val spaced = now - appOpenShown >= Config.APP_OPEN_GAP_MS
        val fresh = ad != null && now - appOpenLoaded < 4 * 60 * 60_000L
        val allowed = if (cold) spaced else Logic.appOpenAllowed(away, now - appOpenShown,
            now - appOpenLoaded, Config.APP_OPEN_MIN_AWAY_MS, Config.APP_OPEN_GAP_MS)
        if (ad != null && fresh && allowed) {
            showAppOpen(activity, ad)
        } else if (!loadingAppOpen && !fresh) {
            loadingAppOpen = true
            AppOpenAd.load(activity.applicationContext, appOpenId, request(),
                object : AppOpenAd.AppOpenAdLoadCallback() {
                    override fun onAdLoaded(loaded: AppOpenAd) {
                        appOpen = loaded
                        appOpenLoaded = SystemClock.elapsedRealtime()
                        loadingAppOpen = false
                        val waiting = opening?.get()
                        if (waiting != null && appOpenLoaded < openingDeadline && resumed(waiting) &&
                            appOpenLoaded - appOpenShown >= Config.APP_OPEN_GAP_MS) showAppOpen(waiting, loaded)
                    }

                    override fun onAdFailedToLoad(error: LoadAdError) {
                        loadingAppOpen = false
                    }
                })
        }
    }

    /** Bigger ads earn more and are easier to see: a large banner (320x100) or a medium rectangle (300x250). */
    /** A slim, full-width banner (about 50-60 dp tall) that fits the screen. */
    fun wide(activity: Activity): AdSize {
        val d = activity.resources.displayMetrics
        return AdSize.getCurrentOrientationAnchoredAdaptiveBannerAdSize(activity, (d.widthPixels / d.density).toInt())
    }

    fun banner(activity: Activity, holder: FrameLayout, size: AdSize = wide(activity)) {
        if (Wallet(activity).adFreeLeft() > 0) {
            (holder.getChildAt(0) as? AdView)?.destroy()
            holder.removeAllViews()
        } else if (!ready) {
            holder.postDelayed({ if (!activity.isDestroyed) banner(activity, holder, size) }, 1000)
        } else if (holder.childCount == 0) {
            val view = AdView(activity)
            view.setAdSize(size)
            view.adUnitId = bannerId
            view.adListener = object : AdListener() {
                override fun onAdImpression() = Backend.adShown(activity)
            }
            holder.addView(view, FrameLayout.LayoutParams(-2, -2, android.view.Gravity.CENTER))
            view.loadAd(request())
        }
    }

    /** Shows a full-screen ad after returning from a video, at most once per gap. */
    fun afterVideo(activity: Activity) {
        if (!enabled || !ready || Wallet(activity).adFreeLeft() > 0) return
        val ad = interstitial
        if (ad != null && videoWatched && SystemClock.elapsedRealtime() - lastShown > Config.INTERSTITIAL_GAP_MS) {
            videoWatched = false
            interstitial = null
            lastShown = SystemClock.elapsedRealtime()
            ad.fullScreenContentCallback = counter(activity)
            ad.show(activity)
        } else if (ad == null) {
            InterstitialAd.load(activity.applicationContext, interstitialId, request(),
                object : InterstitialAdLoadCallback() {
                    override fun onAdLoaded(loaded: InterstitialAd) {
                        interstitial = loaded
                    }
                })
        }
    }

    /** True after a game round ended; the next time the game list is shown it may show a full-screen ad. */
    @Volatile var gameDone = false

    /** Loads a full-screen ad ahead of time so that it is ready when a game round ends. */
    fun warm(activity: Activity) {
        if (!enabled || !ready || interstitial != null || Wallet(activity).adFreeLeft() > 0) return
        InterstitialAd.load(activity.applicationContext, interstitialId, request(),
            object : InterstitialAdLoadCallback() {
                override fun onAdLoaded(loaded: InterstitialAd) {
                    interstitial = loaded
                }
            })
    }

    /** Full-screen ad after playing a game, at most once every [Config.GAME_AD_GAP_MS]. */
    fun afterGame(activity: Activity) {
        if (!enabled || !ready || !gameDone || Wallet(activity).adFreeLeft() > 0) return
        val ad = interstitial
        if (ad != null && SystemClock.elapsedRealtime() - lastShown > Config.GAME_AD_GAP_MS) {
            gameDone = false
            interstitial = null
            lastShown = SystemClock.elapsedRealtime()
            ad.fullScreenContentCallback = counter(activity)
            ad.show(activity)
        } else if (ad == null) warm(activity)
    }

    /** Coins are added only when the SDK reports that the reward was earned. */
    fun watchForCoins(activity: Activity, done: () -> Unit) = rewarded(activity, true, {}, done)

    /** Shows a rewarded ad; [earned] runs only if the ad was watched to the end (used to unlock player themes). */
    fun watchToUnlock(activity: Activity, earned: () -> Unit) = rewarded(activity, false, earned) {}

    private fun rewarded(activity: Activity, coins: Boolean, earned: () -> Unit, done: () -> Unit) {
        if (loadingRewarded) return
        loadingRewarded = true
        toast(activity, "Loading ad…")
        RewardedAd.load(activity.applicationContext, rewardedId, request(), object : RewardedAdLoadCallback() {
            override fun onAdFailedToLoad(error: LoadAdError) {
                loadingRewarded = false
                toast(activity, "No ad available. Check your internet and try again")
            }

            override fun onAdLoaded(ad: RewardedAd) {
                if (activity.isFinishing || activity.isDestroyed) {
                    loadingRewarded = false
                    return
                }
                var claimed = false
                ad.fullScreenContentCallback = object : FullScreenContentCallback() {
                    override fun onAdImpression() = Backend.adShown(activity)

                    override fun onAdDismissedFullScreenContent() {
                        loadingRewarded = false
                        done()
                    }

                    override fun onAdFailedToShowFullScreenContent(error: AdError) {
                        loadingRewarded = false
                    }
                }
                ad.show(activity) {
                    if (!claimed) {
                        claimed = true
                        if (coins) {
                            Wallet(activity).reward()
                            toast(activity, "+${Config.REWARD_COINS} coins")
                        }
                        earned()
                    }
                }
            }
        })
    }

    private fun toast(activity: Activity, text: String) =
        Toast.makeText(activity.applicationContext, text, Toast.LENGTH_SHORT).show()
}
