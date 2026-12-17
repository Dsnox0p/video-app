package com.dsnox.aurix

import android.app.Activity
import android.app.AlertDialog
import android.app.RecoverableSecurityException
import android.content.Intent
import android.hardware.biometrics.BiometricPrompt
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.CancellationSignal
import android.provider.MediaStore
import android.text.InputFilter
import android.text.InputType
import android.view.Gravity
import android.view.WindowManager
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import kotlin.concurrent.thread

/** PIN or fingerprint gate and the list of vault videos. No ads, history or thumbnails here. */
class VaultActivity : ComponentActivity() {
    private lateinit var vault: Vault
    private lateinit var root: LinearLayout
    private var unlocked = false
    private var busy = false
    private var leaving = false
    private var incoming: Uri? = null
    private var moving: VaultItem? = null
    private var restoring: VaultItem? = null

    private val consent = registerForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) {
        leaving = false
        if (it.resultCode == Activity.RESULT_OK) {
            if (Build.VERSION.SDK_INT == 29) deleteOriginal() else moved()
        } else keepOriginal()
    }

    private val create = registerForActivityResult(ActivityResultContracts.CreateDocument("video/*")) { uri ->
        leaving = false
        val item = restoring
        restoring = null
        if (uri != null && item != null) work("Restore ho raha hai", { p -> vault.restoreTo(item, uri, p) }) {
            message("Video restore ho gaya")
        }
    }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        vault = Vault(this)
        incoming = intent.data
        root = column()
        themed(ScrollView(this).apply { fitsSystemWindows = true; addView(root) })
        if (vault.hasPin) lockScreen() else newPin()
    }

    override fun onStop() {
        super.onStop()
        // Lock again when the user leaves, but not for our own player or a system confirmation.
        if (!busy && !leaving && !isChangingConfigurations) finish()
    }

    override fun onResume() {
        super.onResume()
        if (unlocked && !busy) {
            leaving = false
            list()
        }
    }

    private fun pinField(hintText: String) = EditText(this).apply {
        hint = hintText
        inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
        filters = arrayOf(InputFilter.LengthFilter(8))
        setTextColor(TEXT)
        setHintTextColor(MUTED)
        gravity = Gravity.CENTER
    }

    private fun newPin() {
        root.removeAllViews()
        val first = pinField("Naya PIN (4-8 number)")
        val second = pinField("PIN dobara")
        root.addView(title("Private Vault"))
        root.addView(note("PIN bhool gaye to vault ke videos wapas nahi milenge. App uninstall karne ya data " +
            "clear karne se bhi vault ke videos hamesha ke liye chale jaate hain."))
        root.addView(first)
        root.addView(second)
        root.addView(button("PIN set karo") {
            val pin = first.text.toString()
            when {
                pin.length < 4 -> message("Kam se kam 4 number")
                pin != second.text.toString() -> message("Dono PIN alag hain")
                else -> {
                    vault.setPin(pin)
                    unlock()
                }
            }
        })
    }

    private fun lockScreen() {
        root.removeAllViews()
        val pin = pinField("PIN")
        root.addView(title("Vault locked"))
        root.addView(pin)
        root.addView(button("Kholo") {
            when {
                vault.waitSeconds() > 0 -> message("${vault.waitSeconds()} second ruko")
                vault.checkPin(pin.text.toString()) -> unlock()
                else -> message("Galat PIN")
            }
        })
        if (Build.VERSION.SDK_INT >= 28) root.addView(button("Fingerprint se kholo") { fingerprint() })
    }

    private fun fingerprint() {
        if (Build.VERSION.SDK_INT < 28) return
        BiometricPrompt.Builder(this).setTitle("Vault kholo")
            .setNegativeButton("PIN use karo", mainExecutor) { _, _ -> }
            .build()
            .authenticate(CancellationSignal(), mainExecutor, object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult?) = unlock()
                override fun onAuthenticationError(code: Int, text: CharSequence?) = message("$text")
            })
    }

    private fun unlock() {
        unlocked = true
        vault.cleanUp()
        list()
        incoming?.let { uri ->
            incoming = null
            AlertDialog.Builder(this).setTitle("Vault mein move karein?")
                .setMessage("Pehle encrypted copy banegi aur jaanchi jayegi, uske baad hi original delete hoga.")
                .setPositiveButton("Move") { _, _ -> moveIn(uri) }
                .setNegativeButton("Cancel", null).show()
        }
    }

    private fun list() {
        root.removeAllViews()
        val items = vault.items()
        root.addView(title("Private Vault"))
        root.addView(note(if (items.isEmpty()) "Vault khali hai. Video list mein ⋮ dabao, phir \"Vault mein bhejo\"."
        else "${items.size} videos. App uninstall karne se pehle inhe restore kar lena."))
        items.forEach { item ->
            root.addView(button("🔒 ${item.name}\n${Logic.size(item.size)}") { options(item) })
        }
        root.addView(button("PIN badlo") { newPin() })
    }

    private fun options(item: VaultItem) {
        AlertDialog.Builder(this).setTitle(item.name)
            .setItems(arrayOf("Chalao", "Original folder mein restore", "Jagah chun kar restore", "Hamesha ke liye delete")) { _, i ->
                when (i) {
                    0 -> {
                        leaving = true
                        startActivity(Intent(this, VaultPlayerActivity::class.java).putExtra("id", item.id))
                    }
                    1 -> {
                        var folder = ""
                        work("Restore ho raha hai", { p -> folder = vault.restoreOriginal(item, p) }) {
                            message("Restore ho gaya: $folder")
                        }
                    }
                    2 -> {
                        restoring = item
                        leaving = true
                        create.launch(item.name)
                    }
                    else -> AlertDialog.Builder(this).setTitle("Delete karein?")
                        .setMessage("Ye video wapas nahi aayega.")
                        .setPositiveButton("Delete") { _, _ -> vault.remove(item.id); list() }
                        .setNegativeButton("Cancel", null).show()
                }
            }.show()
    }

    private fun work(label: String, job: ((Int) -> Unit) -> Unit, done: () -> Unit) {
        busy = true
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val bar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal)
        val text = TextView(this).apply { setPadding(dp(24), dp(16), dp(24), 0); this.text = "App band mat karna" }
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(text)
            addView(bar, LinearLayout.LayoutParams(-1, -2).apply { setMargins(dp(24), dp(12), dp(24), dp(12)) })
        }
        val dialog = AlertDialog.Builder(this).setTitle(label).setView(box).setCancelable(false).show()
        var last = -1
        thread {
            val error = try {
                job { percent ->
                    if (percent != last) {
                        last = percent
                        runOnUiThread { bar.progress = percent }
                    }
                }
                null
            } catch (e: Exception) {
                e.message ?: e.javaClass.simpleName
            }
            runOnUiThread {
                busy = false
                window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                if (!isDestroyed) {
                    dialog.dismiss()
                    if (error == null) done() else message("Nahi ho paaya: $error")
                    list()
                }
            }
        }
    }

    private var source: Uri? = null

    private fun moveIn(uri: Uri) {
        source = uri
        var added: VaultItem? = null
        work("Encrypt aur verify ho raha hai", { p -> added = vault.add(uri, p) }) {
            moving = added
            if (Build.VERSION.SDK_INT >= 30) {
                leaving = true
                val request = MediaStore.createDeleteRequest(contentResolver, listOf(uri))
                consent.launch(IntentSenderRequest.Builder(request.intentSender).build())
            } else deleteOriginal()
        }
    }

    private fun deleteOriginal() {
        val uri = source ?: return
        try {
            if (contentResolver.delete(uri, null, null) > 0) moved() else keepOriginal()
        } catch (e: SecurityException) {
            if (Build.VERSION.SDK_INT == 29 && e is RecoverableSecurityException) {
                leaving = true
                consent.launch(IntentSenderRequest.Builder(e.userAction.actionIntent.intentSender).build())
            } else keepOriginal()
        }
    }

    private fun moved() {
        moving = null
        message("Video vault mein move ho gaya")
        list()
    }

    /** The original could not or should not be deleted, so the vault copy is dropped again. */
    private fun keepOriginal() {
        moving?.let { vault.remove(it.id) }
        moving = null
        message("Original delete nahi hua, isliye video pehle jaisa hi hai")
        list()
    }
}
