package com.dsnox.aurix

import android.app.Activity
import android.os.SystemClock
import android.widget.FrameLayout
import android.widget.Toast
import com.google.android.gms.ads.AdError
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.AdSize
import com.google.android.gms.ads.AdView
import com.google.android.gms.ads.FullScreenContentCallback
import com.google.android.gms.ads.LoadAdError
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

    private fun request() = AdRequest.Builder().build()

    fun banner(activity: Activity, holder: FrameLayout) {
        if (Wallet(activity).adFreeLeft() > 0) {
            (holder.getChildAt(0) as? AdView)?.destroy()
            holder.removeAllViews()
        } else if (holder.childCount == 0) {
            val view = AdView(activity)
            view.setAdSize(AdSize.BANNER)
            view.adUnitId = Config.BANNER_ID
            holder.addView(view, FrameLayout.LayoutParams(-2, -2, android.view.Gravity.CENTER))
            view.loadAd(request())
        }
    }

    /** Shows a full-screen ad after returning from a video, at most once per gap. */
    fun afterVideo(activity: Activity) {
        if (Wallet(activity).adFreeLeft() > 0) return
        val ad = interstitial
        if (ad != null && videoWatched && SystemClock.elapsedRealtime() - lastShown > Config.INTERSTITIAL_GAP_MS) {
            videoWatched = false
            interstitial = null
            lastShown = SystemClock.elapsedRealtime()
            ad.show(activity)
        } else if (ad == null) {
            InterstitialAd.load(activity.applicationContext, Config.INTERSTITIAL_ID, request(),
                object : InterstitialAdLoadCallback() {
                    override fun onAdLoaded(loaded: InterstitialAd) {
                        interstitial = loaded
                    }
                })
        }
    }

    /** Coins are added only when the SDK reports that the reward was earned. */
    fun watchForCoins(activity: Activity, done: () -> Unit) {
        if (loadingRewarded) return
        loadingRewarded = true
        toast(activity, "Ad load ho raha hai…")
        RewardedAd.load(activity.applicationContext, Config.REWARDED_ID, request(), object : RewardedAdLoadCallback() {
            override fun onAdFailedToLoad(error: LoadAdError) {
                loadingRewarded = false
                toast(activity, "Ad nahi mila, internet check karke dobara try karo")
            }

            override fun onAdLoaded(ad: RewardedAd) {
                if (activity.isFinishing || activity.isDestroyed) {
                    loadingRewarded = false
                    return
                }
                var claimed = false
                ad.fullScreenContentCallback = object : FullScreenContentCallback() {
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
                        Wallet(activity).reward()
                        toast(activity, "+${Config.REWARD_COINS} coins")
                    }
                }
            }
        })
    }

    private fun toast(activity: Activity, text: String) =
        Toast.makeText(activity.applicationContext, text, Toast.LENGTH_SHORT).show()
}
