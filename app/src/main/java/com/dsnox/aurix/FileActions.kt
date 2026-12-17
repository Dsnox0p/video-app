package com.dsnox.aurix

import android.app.AlertDialog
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
            .setItems(arrayOf("Share", "Rename", "Delete", "File info", "Playlist mein daalo", "Vault mein bhejo")) { _, which ->
                when (which) {
                    0 -> share(video)
                    1 -> askName(video)
                    2 -> delete(video)
                    3 -> info(video)
                    4 -> addToPlaylist(video)
                    else -> activity.startActivity(Intent(activity, VaultActivity::class.java).setData(video.uri))
                }
            }.show()
    }

    private fun addToPlaylist(v: Video) {
        val store = Store(activity)
        val names = store.names()
        AlertDialog.Builder(activity).setTitle("Playlist")
            .setItems((listOf("+ Nayi playlist") + names).toTypedArray()) { _, i ->
                if (i > 0) {
                    store.saveList(names[i - 1], (store.tracks(names[i - 1]) + v.uri.toString()).distinct())
                    toast("Add ho gaya")
                } else {
                    val input = EditText(activity)
                    AlertDialog.Builder(activity).setTitle("Playlist ka naam").setView(input)
                        .setPositiveButton("Banao") { _, _ ->
                            val name = input.text.toString().trim()
                            if (name.isEmpty() || name in store.names()) toast("Naya naam likho")
                            else {
                                store.saveList(name, listOf(v.uri.toString()))
                                toast("Playlist ban gayi")
                                changed()
                            }
                        }.setNegativeButton("Cancel", null).show()
                }
            }.show()
    }

    private fun share(v: Video) {
        val send = Intent(Intent.ACTION_SEND).setType("video/*").putExtra(Intent.EXTRA_STREAM, v.uri)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        activity.startActivity(Intent.createChooser(send, "Share video"))
    }

    private fun info(v: Video) {
        AlertDialog.Builder(activity).setTitle("File info")
            .setMessage("Name: ${v.name}\nFolder: ${v.folder}\nSize: ${Logic.size(v.size)}\n" +
                "Duration: ${Logic.time(v.duration)}\nPath: ${v.path}")
            .setPositiveButton("OK", null).show()
    }

    private fun askName(v: Video) {
        val ext = v.name.substringAfterLast('.', "")
        val input = EditText(activity).apply { setText(v.name.substringBeforeLast('.')) }
        AlertDialog.Builder(activity).setTitle("Rename").setView(input)
            .setPositiveButton("Save") { _, _ ->
                val base = input.text.toString().trim()
                if (base.isEmpty() || base.contains('/')) toast("Ye naam nahi chalega")
                else rename(v, if (ext.isEmpty()) base else "$base.$ext")
            }.setNegativeButton("Cancel", null).show()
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

    private fun delete(v: Video) {
        if (Build.VERSION.SDK_INT >= 30) {
            AlertDialog.Builder(activity).setTitle(v.name).setItems(arrayOf("Recycle bin mein bhejo", "Hamesha ke liye delete")) { _, i ->
                val request = if (i == 0) MediaStore.createTrashRequest(activity.contentResolver, listOf(v.uri), true)
                else MediaStore.createDeleteRequest(activity.contentResolver, listOf(v.uri))
                pending = { changed() }
                consent.launch(IntentSenderRequest.Builder(request.intentSender).build())
            }.show()
        } else {
            AlertDialog.Builder(activity).setTitle("Delete karein?").setMessage(v.name)
                .setPositiveButton("Delete") { _, _ -> attempt { remove(v) } }
                .setNegativeButton("Cancel", null).show()
        }
    }

    private fun remove(v: Video) {
        activity.contentResolver.delete(v.uri, null, null)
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
