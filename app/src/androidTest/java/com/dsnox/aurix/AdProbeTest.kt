package com.dsnox.aurix

import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.android.gms.ads.AdListener
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.AdSize
import com.google.android.gms.ads.AdView
import com.google.android.gms.ads.LoadAdError
import com.google.android.gms.ads.MobileAds
import com.google.android.gms.ads.interstitial.InterstitialAd
import com.google.android.gms.ads.interstitial.InterstitialAdLoadCallback
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Only reports: tries to load each ad with the test id and with the real id and logs what Google answers. */
@RunWith(AndroidJUnit4::class)
class AdProbeTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private fun say(text: String) = Log.i("ADPROBE", text)

    private fun banner(label: String, id: String, size: AdSize = AdSize.BANNER) {
        val done = CountDownLatch(1)
        var result = "no answer in 20s"
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val view = AdView(context)
            view.setAdSize(size)
            view.adUnitId = id
            view.adListener = object : AdListener() {
                override fun onAdLoaded() { result = "LOADED"; done.countDown() }
                override fun onAdFailedToLoad(error: LoadAdError) {
                    result = "FAILED code=${error.code} ${error.message}"; done.countDown()
                }
            }
            view.loadAd(AdRequest.Builder().build())
        }
        done.await(20, TimeUnit.SECONDS)
        say("banner $label ($id): $result")
    }

    private fun interstitial(label: String, id: String) {
        val done = CountDownLatch(1)
        var result = "no answer in 20s"
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            InterstitialAd.load(context, id, AdRequest.Builder().build(), object : InterstitialAdLoadCallback() {
                override fun onAdLoaded(ad: InterstitialAd) { result = "LOADED"; done.countDown() }
                override fun onAdFailedToLoad(error: LoadAdError) {
                    result = "FAILED code=${error.code} ${error.message}"; done.countDown()
                }
            })
        }
        done.await(20, TimeUnit.SECONDS)
        say("interstitial $label ($id): $result")
    }

    @Test(timeout = 300_000) fun probe() {
        val ready = CountDownLatch(1)
        InstrumentationRegistry.getInstrumentation().runOnMainSync { MobileAds.initialize(context) { ready.countDown() } }
        say("sdk init: ${ready.await(60, TimeUnit.SECONDS)}")
        val widthDp = (context.resources.displayMetrics.run { widthPixels / density }).toInt()
        val slim = AdSize.getCurrentOrientationAnchoredAdaptiveBannerAdSize(context, widthDp)
        say("slim banner size: ${slim.width}x${slim.height} dp")
        banner("SLIM TEST", Config.TEST_BANNER, slim)
        banner("TEST", Config.TEST_BANNER)
        banner("REAL", "ca-app-pub-2753919919349152/3725365155")
        interstitial("TEST", Config.TEST_INTERSTITIAL)
        interstitial("REAL", "ca-app-pub-2753919919349152/1973299788")
    }
}
