package com.dsnox.aurix

import android.app.AlertDialog
import android.app.Dialog
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.text.Spannable
import android.text.SpannableString
import android.text.style.ForegroundColorSpan
import android.view.Gravity
import android.view.Window
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.app.RecoverableSecurityException
import android.content.ContentValues
import android.content.Intent
import android.media.MediaScannerConnection
import android.os.Build
import android.provider.MediaStore
import android.widget.EditText
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import java.io.File

/** Share, rename, delete and info. Android asks the user to confirm changes to files this app did not create. */
class FileActions(private val activity: ComponentActivity, private val changed: () -> Unit) {
    private var pending: (() -> Unit)? = null
    private val consent = activity.registerForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) {
        val action = pending
        pending = null
        if (it.resultCode == android.app.Activity.RESULT_OK) action?.invoke()
    }

    fun menu(video: Video) {
        AlertDialog.Builder(activity).setTitle(video.name)
            .setItems(arrayOf("Share", "Rename", "Delete", "File info", "Add to playlist", "Move to Privacy Folder")) { _, which ->
                when (which) {
                    0 -> share(video)
                    1 -> askName(video)
                    2 -> deleteMany(listOf(video))
                    3 -> info(video)
                    4 -> addToPlaylist(listOf(video))
                    else -> activity.startActivity(Intent(activity, VaultActivity::class.java).setData(video.uri))
                }
            }.show()
    }

    fun addToPlaylist(videos: List<Video>) {
        if (videos.isEmpty()) return
        val store = Store(activity)
        val names = store.names()
        val uris = videos.map { it.uri.toString() }
        AlertDialog.Builder(activity).setTitle(I18n.tr("Playlist"))
            .setItems((listOf("+ New playlist") + names).toTypedArray()) { _, i ->
                if (i > 0) {
                    store.saveList(names[i - 1], (store.tracks(names[i - 1]) + uris).distinct())
                    toast("Added")
                    changed()
                } else {
                    val input = EditText(activity)
                    AlertDialog.Builder(activity).setTitle(I18n.tr("Playlist name")).setView(input)
                        .setPositiveButton(I18n.tr("Create")) { _, _ ->
                            val name = input.text.toString().trim()
                            if (name.isEmpty() || name in store.names()) toast("Type a new name")
                            else {
                                store.saveList(name, uris.distinct())
                                toast("Playlist created")
                                changed()
                            }
                        }.setNegativeButton(I18n.tr("Cancel"), null).show()
                }
            }.show()
    }

    private fun share(v: Video) {
        val send = Intent(Intent.ACTION_SEND).setType("video/*").putExtra(Intent.EXTRA_STREAM, v.uri)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        activity.startActivity(Intent.createChooser(send, "Share video"))
    }

    private fun info(v: Video) {
        AlertDialog.Builder(activity).setTitle(I18n.tr("File info"))
            .setMessage("Name: ${v.name}\nFolder: ${v.folder}\nSize: ${Logic.size(v.size)}\n" +
                "Duration: ${Logic.time(v.duration)}\nPath: ${v.path}")
            .setPositiveButton(I18n.tr("OK"), null).show()
    }

    private fun askName(v: Video) {
        val ext = v.name.substringAfterLast('.', "")
        val input = EditText(activity).apply { setText(v.name.substringBeforeLast('.')) }
        AlertDialog.Builder(activity).setTitle(I18n.tr("Rename")).setView(input)
            .setPositiveButton(I18n.tr("Save")) { _, _ ->
                val base = input.text.toString().trim()
                if (base.isEmpty() || base.contains('/')) toast("This name is not allowed")
                else rename(v, if (ext.isEmpty()) base else "$base.$ext")
            }.setNegativeButton(I18n.tr("Cancel"), null).show()
    }

    private fun rename(v: Video, name: String) {
        if (Build.VERSION.SDK_INT >= 30) {
            val request = MediaStore.createWriteRequest(activity.contentResolver, listOf(v.uri))
            pending = { attempt { update(v, name) } }
            consent.launch(IntentSenderRequest.Builder(request.intentSender).build())
        } else attempt {
            if (Build.VERSION.SDK_INT == 29) update(v, name) else {
                val from = File(v.path)
                val to = File(from.parentFile, name)
                check(!to.exists() && from.renameTo(to)) { "rename failed" }
                MediaScannerConnection.scanFile(activity, arrayOf(from.path, to.path), null) { _, _ ->
                    activity.runOnUiThread(changed)
                }
            }
        }
    }

    private fun update(v: Video, name: String) {
        val values = ContentValues().apply { put(MediaStore.Video.Media.DISPLAY_NAME, name) }
        check(activity.contentResolver.update(v.uri, values, null, null) > 0) { "rename failed" }
    }

    /** The delete box: Recycle Bin (Android 11 and newer) or delete for good, for one or many videos. */
    fun deleteMany(videos: List<Video>) {
        if (videos.isEmpty()) return
        val dialog = Dialog(activity)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        val trashAvailable = Build.VERSION.SDK_INT >= 30
        val box = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            background = activity.rounded(Color.parseColor("#3A3A3D"), 18)
            setPadding(activity.dp(20), activity.dp(16), activity.dp(20), activity.dp(20))
        }
        val title = SpannableString("Delete the following ${videos.size} files").apply {
            val start = "Delete the following ".length
            setSpan(ForegroundColorSpan(ACCENT), start, start + videos.size.toString().length, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        box.addView(LinearLayout(activity).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(TextView(activity).apply {
                text = title
                textSize = 20f
                setTextColor(Color.WHITE)
                typeface = Typeface.DEFAULT_BOLD
            }, LinearLayout.LayoutParams(0, -2, 1f))
            addView(activity.iconButton(R.drawable.ic_close, "Close") { dialog.dismiss() })
        })
        // Two thin bars above the card give the look of a stack when several files are chosen.
        if (videos.size > 1) {
            repeat(2) { i ->
                box.addView(android.view.View(activity).apply { background = activity.rounded(Color.parseColor("#4A4A4E"), 6) },
                    LinearLayout.LayoutParams(-1, activity.dp(6)).apply {
                        setMargins(activity.dp(14 + i * 8), activity.dp(if (i == 0) 14 else 2), activity.dp(14 + i * 8), 0)
                    })
            }
        }
        box.addView(LinearLayout(activity).apply {
            gravity = Gravity.CENTER_VERTICAL
            background = activity.rounded(Color.parseColor("#4A4A4E"), 12)
            setPadding(activity.dp(8), activity.dp(8), activity.dp(8), activity.dp(8))
            addView(activity.thumbnail(videos.first(), 0, activity.dp(88), activity.dp(54)))
            addView(activity.label(videos.first().name, 15f).apply {
                maxLines = 2
                ellipsize = android.text.TextUtils.TruncateAt.END
                setPadding(activity.dp(12), 0, 0, 0)
            }, LinearLayout.LayoutParams(0, -2, 1f))
        }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = activity.dp(if (videos.size > 1) 0 else 14) })

        fun button(text: String, filled: Boolean, click: () -> Unit) = box.addView(TextView(activity).apply {
            this.text = text
            textSize = 17f
            gravity = Gravity.CENTER
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(if (filled) Color.BLACK else ACCENT)
            background = if (filled) activity.rounded(ACCENT, 10) else android.graphics.drawable.GradientDrawable().apply {
                setStroke(activity.dp(2), ACCENT)
                cornerRadius = activity.dp(10).toFloat()
            }
            setOnClickListener { dialog.dismiss(); click() }
        }, LinearLayout.LayoutParams(-1, activity.dp(52)).apply { topMargin = activity.dp(16) })
        if (trashAvailable) {
            button("Permanently Delete", false) { remove(videos, permanent = true) }
            button("Move to Recycle Bin", true) { remove(videos, permanent = false) }
            box.addView(LinearLayout(activity).apply {
                gravity = Gravity.TOP
                addView(ImageView(activity).apply { setImageResource(R.drawable.ic_info) },
                    LinearLayout.LayoutParams(activity.dp(18), activity.dp(18)).apply { topMargin = activity.dp(2) })
                addView(activity.label("Files moved to the Recycle Bin are cleared after 30 days. You can restore them " +
                    "from Recycle Bin (Me tab).", 14f, MUTED).apply { setPadding(activity.dp(8), 0, 0, 0) })
            }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = activity.dp(14) })
        } else {
            button("Delete", true) { remove(videos, permanent = true) }
            box.addView(activity.label("This phone has no Recycle Bin. Deleted videos cannot be restored.", 14f, MUTED),
                LinearLayout.LayoutParams(-1, -2).apply { topMargin = activity.dp(14) })
        }
        dialog.setContentView(box)
        dialog.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            setLayout((activity.resources.displayMetrics.widthPixels * 0.92f).toInt().coerceAtMost(activity.dp(520)), -2)
        }
        dialog.show()
    }

    private var failed = 0

    private fun remove(videos: List<Video>, permanent: Boolean) {
        if (Build.VERSION.SDK_INT >= 30) {
            val uris = videos.map { it.uri }
            val request = if (permanent) MediaStore.createDeleteRequest(activity.contentResolver, uris)
            else MediaStore.createTrashRequest(activity.contentResolver, uris, true)
            pending = { changed() }
            consent.launch(IntentSenderRequest.Builder(request.intentSender).build())
        } else {
            failed = 0
            deleteOneByOne(videos.toMutableList())
        }
    }

    /** Android 10 and older: delete each video; Android 10 may ask the user once for files it does not own. */
    private fun deleteOneByOne(queue: MutableList<Video>) {
        while (queue.isNotEmpty()) {
            val v = queue.first()
            try {
                activity.contentResolver.delete(v.uri, null, null)
                queue.removeAt(0)
            } catch (e: Exception) {
                if (Build.VERSION.SDK_INT == 29 && e is RecoverableSecurityException) {
                    pending = { deleteOneByOne(queue) }
                    consent.launch(IntentSenderRequest.Builder(e.userAction.actionIntent.intentSender).build())
                    return
                }
                queue.removeAt(0)
                failed++
            }
        }
        if (failed > 0) toast("$failed files could not be deleted")
        changed()
    }

    private fun attempt(block: () -> Unit) {
        try {
            block()
            changed()
        } catch (e: Exception) {
            if (Build.VERSION.SDK_INT == 29 && e is RecoverableSecurityException) {
                pending = { attempt(block) }
                consent.launch(IntentSenderRequest.Builder(e.userAction.actionIntent.intentSender).build())
            } else toast("Nahi ho paaya: ${e.message}")
        }
    }

    private fun toast(s: String) = Toast.makeText(activity, s, Toast.LENGTH_LONG).show()
}
