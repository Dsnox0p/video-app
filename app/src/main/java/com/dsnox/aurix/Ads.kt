package com.dsnox.aurix

import android.app.Activity
import android.os.SystemClock
import android.widget.FrameLayout
import android.widget.Toast
import com.inmobi.ads.AdMetaInfo
import com.inmobi.ads.InMobiAdRequestStatus
import com.inmobi.ads.InMobiBanner
import com.inmobi.ads.InMobiInterstitial
import com.inmobi.ads.listeners.BannerAdEventListener
import com.inmobi.ads.listeners.InterstitialAdEventListener

/** All advertising goes through here (InMobi only). Vault screens never call it. No app data is sent in ad requests. */
object Ads {
    /** A banner size in dp. */
    class Slot(val w: Int, val h: Int)

    val MEDIUM = Slot(300, 250)

    private var imInterstitial: InMobiInterstitial? = null
    private var imLoadingInterstitial = false
    private var loadingRewarded = false
    private var lastShown = SystemClock.elapsedRealtime()
    var videoWatched = false

    /** Set once the ads SDK has finished starting. Loading earlier would throw. */
    @Volatile var ready = false

    /** Tests switch ads off so that no full-screen ad can cover a screen under test. */
    @Volatile var enabled = true

    /**
     * Safe mode: no ads at all on this phone. Test builds are always in safe mode. In a release build the owner
     * can switch it (About -> tap the version 7 times) so that a real ad is never tapped by mistake.
     */
    @Volatile var testAds = BuildConfig.DEBUG

    /** True when ads will be asked for: InMobi IDs are filled in and safe mode is off. Decided at start-up. */
    @Volatile var inmobi = false
        private set

    /** The last thing the ad network told us. Shown in About so that a missing ad can be explained. */
    @Volatile var lastResult = "no ad asked for yet"

    fun loadSetting(context: android.content.Context) {
        testAds = BuildConfig.DEBUG || context.getSharedPreferences("ads", android.content.Context.MODE_PRIVATE)
            .getBoolean("test", false)
        inmobi = !testAds && BuildConfig.INMOBI_ACCOUNT.isNotEmpty() && BuildConfig.INMOBI_BANNER.toLongOrNull() != null
    }

    fun toggleTestAds(context: android.content.Context): Boolean {
        val now = !testAds
        context.getSharedPreferences("ads", android.content.Context.MODE_PRIVATE).edit().putBoolean("test", now).apply()
        testAds = now || BuildConfig.DEBUG
        return testAds
    }

    fun statusLine() = (if (inmobi) "InMobi" else "safe mode, no ads") +
        " · " + (if (ready) "started" else "not started") + " · " + lastResult

    private fun id(text: String) = text.toLongOrNull()

    /** The ads SDK finished starting. */
    fun sdkReady() {
        ready = true
    }

    /** A slim banner (320x50 dp) that fits every phone width. */
    fun wide(@Suppress("UNUSED_PARAMETER") activity: Activity) = Slot(320, 50)

    /** Removes an ad view from its holder. */
    fun destroyIn(holder: FrameLayout) {
        (holder.getChildAt(0) as? InMobiBanner)?.destroy()
        holder.removeAllViews()
    }

    fun banner(activity: Activity, holder: FrameLayout, size: Slot = wide(activity)) {
        if (!enabled || !inmobi) return
        if (Wallet(activity).adFreeLeft() > 0) {
            destroyIn(holder)
        } else if (!ready) {
            holder.postDelayed({ if (!activity.isDestroyed) banner(activity, holder, size) }, 1000)
        } else if (holder.childCount == 0) {
            val placement = id(BuildConfig.INMOBI_BANNER) ?: return
            val view = InMobiBanner(activity, placement)
            view.setListener(object : BannerAdEventListener() {
                override fun onAdLoadSucceeded(ad: InMobiBanner, info: AdMetaInfo) {
                    lastResult = "banner loaded"
                }

                override fun onAdLoadFailed(ad: InMobiBanner, status: InMobiAdRequestStatus) {
                    lastResult = "banner failed: ${status.statusCode} ${status.message}"
                }

                override fun onAdImpression(ad: InMobiBanner) = Backend.adShown(activity)
            })
            val d = activity.resources.displayMetrics.density
            holder.addView(view, FrameLayout.LayoutParams((size.w * d).toInt(), (size.h * d).toInt(),
                android.view.Gravity.CENTER))
            view.load()
        }
    }

    private fun loadInterstitial(activity: Activity) {
        val placement = id(BuildConfig.INMOBI_INTERSTITIAL) ?: return
        if (imLoadingInterstitial || imInterstitial != null) return
        imLoadingInterstitial = true
        val ad = InMobiInterstitial(activity, placement, object : InterstitialAdEventListener() {
            override fun onAdLoadSucceeded(ad: InMobiInterstitial, info: AdMetaInfo) {
                imLoadingInterstitial = false
                imInterstitial = ad
                lastResult = "full-screen ad loaded"
            }

            override fun onAdLoadFailed(ad: InMobiInterstitial, status: InMobiAdRequestStatus) {
                imLoadingInterstitial = false
                lastResult = "full-screen failed: ${status.statusCode} ${status.message}"
            }

            override fun onAdDisplayed(ad: InMobiInterstitial, info: AdMetaInfo) = Backend.adShown(activity)

            override fun onAdDismissed(ad: InMobiInterstitial) {
                imInterstitial = null
            }
        })
        ad.load()
    }

    /** Shows a full-screen ad after returning from a video, at most once per gap. */
    fun afterVideo(activity: Activity) {
        if (!enabled || !inmobi || !ready || Wallet(activity).adFreeLeft() > 0) return
        val shown = imInterstitial
        if (shown != null && shown.isReady() && videoWatched &&
            SystemClock.elapsedRealtime() - lastShown > Config.INTERSTITIAL_GAP_MS) {
            videoWatched = false
            lastShown = SystemClock.elapsedRealtime()
            shown.show()
        } else if (shown == null) loadInterstitial(activity)
    }

    /** Loads a full-screen ad ahead of time so that it is ready when it is needed. */
    fun warm(activity: Activity) {
        if (!enabled || !inmobi || !ready || Wallet(activity).adFreeLeft() > 0) return
        loadInterstitial(activity)
    }

    /** Coins are added only when the SDK reports that the reward was earned. */
    fun watchForCoins(activity: Activity, done: () -> Unit) = rewarded(activity, true, {}, done)

    /** Shows a rewarded ad; [earned] runs only if the ad was watched to the end (used to unlock player themes). */
    fun watchToUnlock(activity: Activity, earned: () -> Unit) = rewarded(activity, false, earned) {}

    /** InMobi shows rewarded video through its interstitial class; the reward is given when it reports it unlocked. */
    private fun rewarded(activity: Activity, coins: Boolean, earned: () -> Unit, done: () -> Unit) {
        if (loadingRewarded) return
        val placement = id(BuildConfig.INMOBI_REWARDED)
        if (!inmobi || !ready || placement == null) {
            toast(activity, "No ad available. Check your internet and try again")
            return
        }
        loadingRewarded = true
        toast(activity, "Loading ad…")
        var claimed = false
        val ad = InMobiInterstitial(activity, placement, object : InterstitialAdEventListener() {
            override fun onAdLoadSucceeded(ad: InMobiInterstitial, info: AdMetaInfo) {
                if (activity.isFinishing || activity.isDestroyed) loadingRewarded = false else ad.show()
            }

            override fun onAdLoadFailed(ad: InMobiInterstitial, status: InMobiAdRequestStatus) {
                loadingRewarded = false
                lastResult = "rewarded failed: ${status.statusCode} ${status.message}"
                toast(activity, "No ad available. Check your internet and try again")
            }

            override fun onAdDisplayed(ad: InMobiInterstitial, info: AdMetaInfo) = Backend.adShown(activity)

            override fun onRewardsUnlocked(ad: InMobiInterstitial, rewards: MutableMap<Any, Any>?) {
                if (claimed) return
                claimed = true
                if (coins) {
                    Wallet(activity).reward()
                    toast(activity, "+${Config.REWARD_COINS} coins")
                }
                earned()
            }

            override fun onAdDismissed(ad: InMobiInterstitial) {
                loadingRewarded = false
                done()
            }

            override fun onAdDisplayFailed(ad: InMobiInterstitial) {
                loadingRewarded = false
            }
        })
        ad.load()
    }

    private fun toast(activity: Activity, text: String) =
        Toast.makeText(activity.applicationContext, text, Toast.LENGTH_SHORT).show()
}
