package com.dsnox.aurix

import android.app.Activity
import android.content.Context
import android.telephony.TelephonyManager
import java.util.Locale

/**
 * Starts the ads SDK. Ads are not started for people in the EU, UK and Switzerland, where the law asks for a
 * consent screen that this app does not have. The country comes from the SIM and network, then the phone's region.
 */
object Consent {
    private var started = false

    private val NEEDS_CONSENT = setOf("AT", "BE", "BG", "HR", "CY", "CZ", "DK", "EE", "FI", "FR", "DE", "GR", "HU",
        "IE", "IT", "LV", "LT", "LU", "MT", "NL", "PL", "PT", "RO", "SK", "SI", "ES", "SE", "IS", "LI", "NO", "GB", "CH")

    fun needsConsent(country: String) = country.uppercase(Locale.ROOT) in NEEDS_CONSENT

    private fun country(context: Context): String {
        val tm = context.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager
        val fromPhone = listOf(tm?.networkCountryIso, tm?.simCountryIso).firstOrNull { !it.isNullOrBlank() }
        return fromPhone ?: Locale.getDefault().country
    }

    fun start(activity: Activity) {
        if (started) return
        started = true
        if (!Ads.enabled || !Ads.inmobi) return
        if (needsConsent(country(activity))) {
            Ads.lastResult = "ads are off in your country until a consent screen is added"
            return
        }
        val app = activity.applicationContext
        val consent = org.json.JSONObject().put("gdpr_consent_available", false).put("gdpr", "0")
        android.os.Handler(android.os.Looper.getMainLooper()).post {
            com.inmobi.sdk.InMobiSdk.init(app, BuildConfig.INMOBI_ACCOUNT, consent,
                object : com.inmobi.sdk.SdkInitializationListener {
                    override fun onInitializationComplete(error: Error?) {
                        Ads.lastResult = if (error == null) "InMobi started" else "InMobi start failed: ${error.message}"
                        if (error == null) Ads.sdkReady()
                    }
                })
        }
    }
}
