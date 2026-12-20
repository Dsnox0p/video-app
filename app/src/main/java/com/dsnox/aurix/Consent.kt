package com.dsnox.aurix

import android.app.Activity
import com.google.android.gms.ads.MobileAds
import com.google.android.ump.ConsentInformation
import com.google.android.ump.ConsentRequestParameters
import com.google.android.ump.UserMessagingPlatform

/**
 * Asks for ad consent where the law requires it (for example in the EU and UK) before the ads SDK
 * starts. The message itself is set up in the AdMob account under Privacy & messaging.
 */
object Consent {
    private var started = false
    private var initialised = false

    fun start(activity: Activity) {
        if (started) return
        started = true
        if (!Ads.enabled) return
        val info = UserMessagingPlatform.getConsentInformation(activity)
        info.requestConsentInfoUpdate(activity, ConsentRequestParameters.Builder().build(), {
            UserMessagingPlatform.loadAndShowConsentFormIfRequired(activity) { initialise(activity, info) }
        }, { initialise(activity, info) })
        // A person who agreed on an earlier visit can see ads even while the update is still loading.
        initialise(activity, info)
    }

    private fun initialise(activity: Activity, info: ConsentInformation) {
        if (initialised || !info.canRequestAds()) return
        initialised = true
        val app = activity.applicationContext
        Thread { MobileAds.initialize(app) { Ads.sdkReady() } }.start()
    }

    /** True when the law asks for a way to change the choice later. */
    fun canChange(activity: Activity) = UserMessagingPlatform.getConsentInformation(activity)
        .privacyOptionsRequirementStatus == ConsentInformation.PrivacyOptionsRequirementStatus.REQUIRED

    fun change(activity: Activity) = UserMessagingPlatform.showPrivacyOptionsForm(activity) { }
}
