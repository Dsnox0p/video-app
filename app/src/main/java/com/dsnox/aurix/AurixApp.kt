package com.dsnox.aurix

import android.app.Activity
import android.app.Application
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.decode.VideoFrameDecoder

class AurixApp : Application(), ImageLoaderFactory {
    override fun onCreate() {
        super.onCreate()
        I18n.init(this)
        Themes.load(this)
        Downloads.init(this)
        Ads.loadSetting(this)
        watchAppOpen()
    }

    /** Counts visible screens to notice a return from the background. Vault and player never get this ad. */
    private fun watchAppOpen() = registerActivityLifecycleCallbacks(object : ActivityLifecycleCallbacks {
        private var visible = 0
        private var leftAt = 0L
        private var rotating = false

        private val handler = Handler(Looper.getMainLooper())
        private val beat = object : Runnable {
            override fun run() {
                Backend.beat(this@AurixApp)
                handler.postDelayed(this, 10 * 60_000L)
            }
        }

        override fun onActivityStarted(activity: Activity) {
            I18n.direction(activity.window.decorView)
            if (visible == 0 && !rotating) {
                handler.removeCallbacks(beat)
                handler.post(beat)
            }
            visible++
        }

        override fun onActivityStopped(activity: Activity) {
            rotating = activity.isChangingConfigurations
            if (--visible == 0 && !rotating) {
                leftAt = SystemClock.elapsedRealtime()
                handler.removeCallbacks(beat)
            }
        }

        override fun onActivityCreated(activity: Activity, state: Bundle?) {}
        override fun onActivityResumed(activity: Activity) { Consent.start(activity) }
        override fun onActivityPaused(activity: Activity) {}
        override fun onActivitySaveInstanceState(activity: Activity, out: Bundle) {}
        override fun onActivityDestroyed(activity: Activity) {}
    })

    override fun newImageLoader() = ImageLoader.Builder(this)
        .components { add(VideoFrameDecoder.Factory()) }
        .crossfade(true)
        .build()
}
