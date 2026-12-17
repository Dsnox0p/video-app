package com.dsnox.aurix

import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.decode.VideoFrameDecoder
import com.google.android.gms.ads.MobileAds

class AurixApp : Application(), ImageLoaderFactory {
    override fun onCreate() {
        super.onCreate()
        Themes.load(this)
        Thread { MobileAds.initialize(this) }.start()
    }

    override fun newImageLoader() = ImageLoader.Builder(this)
        .components { add(VideoFrameDecoder.Factory()) }
        .crossfade(true)
        .build()
}
