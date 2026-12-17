package com.dsnox.aurix

import android.app.AlertDialog
import android.content.ContentUris
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.widget.LinearLayout
import android.widget.ScrollView
import androidx.activity.ComponentActivity
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts

/** Android 11 and newer keep trashed media for about 30 days; this lists the trashed videos. */
class TrashActivity : ComponentActivity() {
    private val consent = registerForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { build() }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        build()
    }

    private fun build() {
        val content = column()
        content.addView(title("Recycle bin"))
        if (Build.VERSION.SDK_INT < 30) content.addView(note("Recycle bin Android 11 ya usse naye phone par milta hai."))
        else {
            val items = mutableListOf<Pair<Uri, String>>()
            val base = MediaStore.Video.Media.EXTERNAL_CONTENT_URI
            val args = Bundle().apply { putInt(MediaStore.QUERY_ARG_MATCH_TRASHED, MediaStore.MATCH_ONLY) }
            runCatching {
                contentResolver.query(base, arrayOf(MediaStore.Video.Media._ID, MediaStore.Video.Media.DISPLAY_NAME),
                    args, null)?.use {
                    while (it.moveToNext()) {
                        items += ContentUris.withAppendedId(base, it.getLong(0)) to (it.getString(1) ?: "video")
                    }
                }
            }
            content.addView(note(if (items.isEmpty()) "Recycle bin khali hai. Phone ise lagbhag 30 din rakhta hai."
            else "${items.size} videos. Phone inhe lagbhag 30 din baad khud delete kar deta hai."))
            items.forEach { (uri, name) -> content.addView(button(name) { options(uri, name) }) }
        }
        themed(ScrollView(this).apply { fitsSystemWindows = true; addView(content) })
    }

    private fun options(uri: Uri, name: String) {
        if (Build.VERSION.SDK_INT < 30) return
        AlertDialog.Builder(this).setTitle(name).setItems(arrayOf("Restore", "Hamesha ke liye delete")) { _, i ->
            val request = if (i == 0) MediaStore.createTrashRequest(contentResolver, listOf(uri), false)
            else MediaStore.createDeleteRequest(contentResolver, listOf(uri))
            consent.launch(IntentSenderRequest.Builder(request.intentSender).build())
        }.show()
    }
}
