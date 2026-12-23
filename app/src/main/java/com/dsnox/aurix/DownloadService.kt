package com.dsnox.aurix

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat

/** Notifications of the downloader. */
object DlNotify {
    const val PROGRESS = "nova_downloads"
    const val DONE = "nova_downloads_done"

    fun channels(context: Context) {
        if (Build.VERSION.SDK_INT < 26) return
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(PROGRESS, "Downloads in progress", NotificationManager.IMPORTANCE_LOW))
        manager.createNotificationChannel(
            NotificationChannel(DONE, "Finished downloads", NotificationManager.IMPORTANCE_DEFAULT))
    }

    private fun open(context: Context): PendingIntent = PendingIntent.getActivity(
        context, 0, Intent(context, DownloadsActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

    fun progress(context: Context): Notification {
        channels(context)
        val running = Downloads.items.filter { it.state == Dl.RUNNING || it.state == Dl.QUEUED }
        val speed = Downloads.totalSpeed()
        val text = if (running.isEmpty()) "Finishing" else
            "${running.size} " + (if (running.size == 1) "download" else "downloads") + if (speed > 0) " · " + DlLogic.rate(speed) else ""
        val builder = NotificationCompat.Builder(context, PROGRESS)
            .setSmallIcon(R.drawable.ic_stat_download)
            .setContentTitle("Nova Player downloads")
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(open(context))
        val first = running.firstOrNull { it.total > 0 }
        if (running.size == 1 && first != null) builder.setProgress(100, (first.progress * 100).toInt(), false)
        else builder.setProgress(0, 0, true)
        return builder.build()
    }

    private fun allowed(context: Context) =
        Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    fun done(context: Context, d: Dl) {
        if (!allowed(context)) return
        channels(context)
        val n = NotificationCompat.Builder(context, DONE)
            .setSmallIcon(R.drawable.ic_stat_download)
            .setContentTitle("Download complete")
            .setContentText(d.name)
            .setAutoCancel(true)
            .setContentIntent(open(context))
            .build()
        runCatching { NotificationManagerCompat.from(context).notify(d.id.hashCode(), n) }
    }
}

/**
 * Keeps downloads alive while the app is in the background. It asks the manager for fresh numbers once
 * a second and closes itself when nothing is running.
 */
class DownloadService : Service() {
    private val handler = Handler(Looper.getMainLooper())
    private val loop = object : Runnable {
        override fun run() {
            Downloads.tick()
            if (!Downloads.active()) {
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return
            }
            runCatching {
                getSystemService(NotificationManager::class.java).notify(ID, DlNotify.progress(this@DownloadService))
            }
            handler.postDelayed(this, 1000)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        Downloads.init(applicationContext)
        val notification = DlNotify.progress(this)
        if (Build.VERSION.SDK_INT >= 29) startForeground(ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        else startForeground(ID, notification)
        handler.removeCallbacks(loop)
        handler.post(loop)
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        handler.removeCallbacks(loop)
        super.onDestroy()
    }

    companion object {
        const val ID = 4107
    }
}
