package com.dsnox.aurix

import android.app.Activity
import android.app.AlertDialog
import android.app.Dialog
import android.app.RecoverableSecurityException
import android.content.ContentUris
import android.content.Intent
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.hardware.biometrics.BiometricPrompt
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.CancellationSignal
import android.provider.MediaStore
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.Window
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import kotlin.concurrent.thread

/** PIN or fingerprint gate and the list of vault files. No ads, history or thumbnails here. */
class VaultActivity : ComponentActivity() {
    companion object {
        /** Hides the screen from screenshots and recent apps. Only tests turn this off. */
        @Volatile var secure = true
    }

    private lateinit var vault: Vault
    private lateinit var frame: FrameLayout
    private lateinit var root: LinearLayout
    private var fab: View? = null
    private var bar: View? = null
    private var selecting = false
    private val chosen = linkedSetOf<String>()
    private val thumbs = HashMap<String, android.graphics.Bitmap>()
    private val worker = java.util.concurrent.Executors.newSingleThreadExecutor()
    private var unlocked = false
    private var busy = false
    private var leaving = false
    private var music = false
    private var incoming: Uri? = null
    private var restoring: VaultItem? = null

    /** Originals still to be deleted, each with the vault copy that stands in for it. */
    private val pending = mutableListOf<Pair<Uri, VaultItem>>()

    private val consent = registerForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) {
        leaving = false
        if (it.resultCode == Activity.RESULT_OK) {
            if (Build.VERSION.SDK_INT == 29) deleteOriginals() else moved()
        } else keepOriginals()
    }

    private val create = registerForActivityResult(ActivityResultContracts.CreateDocument("*/*")) { uri ->
        leaving = false
        val item = restoring
        restoring = null
        if (uri != null && item != null) work("Restore ho raha hai", { p -> vault.restoreTo(item, uri, p) }) {
            message("File restore ho gayi")
        }
    }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        if (secure) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        vault = Vault(this)
        incoming = intent.data
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(8), dp(12), dp(110))
        }
        frame = FrameLayout(this).apply {
            fitsSystemWindows = true
            addView(ScrollView(context).apply { addView(root) }, FrameLayout.LayoutParams(-1, -1))
        }
        themed(frame)
        onBackPressedDispatcher.addCallback(this, object : androidx.activity.OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (selecting) leaveSelect() else {
                    isEnabled = false
                    onBackPressedDispatcher.onBackPressed()
                }
            }
        })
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

    override fun onDestroy() {
        super.onDestroy()
        worker.shutdownNow()
        thumbs.clear()
    }

    private fun clear() {
        fab?.let { frame.removeView(it) }
        bar?.let { frame.removeView(it) }
        fab = null
        bar = null
        root.removeAllViews()
    }

    // ---- PIN pad ----

    private fun pinScreen(hint: String, fingerprint: Boolean, footer: String? = null, done: (String) -> Unit): Unit {
        clear()
        root.addView(title("Privacy Folder"))
        root.addView(label(hint, 16f).apply { gravity = Gravity.CENTER; setPadding(0, dp(28), 0, dp(16)) })
        val typed = StringBuilder()
        val boxes = (0 until 4).map {
            label("", 26f).apply { gravity = Gravity.CENTER }
        }
        fun refresh() = boxes.forEachIndexed { i, box ->
            box.text = if (i < typed.length) "●" else ""
            box.background = GradientDrawable().apply {
                setColor(CARD)
                cornerRadius = dp(10).toFloat()
                if (i == typed.length) setStroke(dp(2), ACCENT)
            }
        }
        refresh()
        root.addView(LinearLayout(this).apply {
            gravity = Gravity.CENTER
            boxes.forEach { addView(it, LinearLayout.LayoutParams(dp(56), dp(56)).apply { setMargins(dp(8), 0, dp(8), 0) }) }
        })
        fun press(digit: String) {
            if (typed.length >= 4) return
            typed.append(digit)
            refresh()
            if (typed.length == 4) {
                val pin = typed.toString()
                frame.postDelayed({
                    typed.clear()
                    refresh()
                    done(pin)
                }, 120)
            }
        }
        root.addView(label("", 12f).apply { setPadding(0, dp(18), 0, 0) })
        listOf(listOf("1", "2", "3"), listOf("4", "5", "6"), listOf("7", "8", "9"), listOf("", "0", "⌫")).forEach { keys ->
            root.addView(LinearLayout(this).apply {
                keys.forEach { key ->
                    addView(label(key, 28f).apply {
                        gravity = Gravity.CENTER
                        contentDescription = if (key == "⌫") "Delete" else key
                        if (key.isNotEmpty()) setOnClickListener {
                            if (key == "⌫") {
                                if (typed.isNotEmpty()) typed.deleteCharAt(typed.length - 1)
                                refresh()
                            } else press(key)
                        }
                    }, LinearLayout.LayoutParams(0, dp(72), 1f))
                }
            })
        }
        if (fingerprint && Build.VERSION.SDK_INT >= 28) {
            root.addView(label("Fingerprint se kholo", 15f, ACCENT).apply {
                gravity = Gravity.CENTER
                setPadding(0, dp(18), 0, dp(8))
                setOnClickListener { fingerprint() }
            })
        }
        if (footer != null) root.addView(note(footer).apply { gravity = Gravity.CENTER; setPadding(dp(8), dp(12), dp(8), 0) })
    }

    private fun newPin(): Unit = pinScreen("Naya PIN banao (4 number)", false,
        "PIN bhool gaye to vault ki files wapas nahi milengi. App uninstall karne ya data clear karne se bhi " +
            "vault ki files hamesha ke liye chali jaati hain.") { first ->
        pinScreen("PIN dobara daalo", false) { second ->
            if (first == second) {
                vault.setPin(first)
                unlock()
            } else {
                message("Dono PIN alag hain")
                newPin()
            }
        }
    }

    private fun lockScreen(): Unit = pinScreen("Enter the PIN", true) { pin ->
        when {
            vault.waitSeconds() > 0 -> {
                message("${vault.waitSeconds()} second ruko")
                lockScreen()
            }
            vault.checkPin(pin) -> unlock()
            else -> {
                message("Galat PIN")
                lockScreen()
            }
        }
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
            confirmMove(listOf(uri))
        }
    }

    private fun confirmMove(uris: List<Uri>) {
        AlertDialog.Builder(this).setTitle("Vault mein move karein?")
            .setMessage("Pehle encrypted copy banegi aur jaanchi jayegi, uske baad hi original delete hoga.")
            .setPositiveButton("Move") { _, _ -> moveIn(uris) }
            .setNegativeButton("Cancel", null).show()
    }

    // ---- list ----

    private fun tabs() = LinearLayout(this).apply {
        setPadding(0, dp(4), 0, dp(4))
        listOf("VIDEO", "MUSIC").forEachIndexed { i, name ->
            val on = (i == 1) == music
            addView(context.tabLabel(name, on, 16f).apply {
                setOnClickListener { music = i == 1; list() }
            }, LinearLayout.LayoutParams(0, -2, 1f))
        }
    }

    private fun shown() = vault.items().filter { music == it.mime.startsWith("audio") }

    private fun startSelect(item: VaultItem?) {
        selecting = true
        chosen.clear()
        item?.let { chosen += it.id }
        list()
    }

    private fun leaveSelect() {
        selecting = false
        chosen.clear()
        list()
    }

    private fun toggleAll() {
        val all = shown()
        val everything = all.isNotEmpty() && chosen.size == all.size
        chosen.clear()
        if (!everything) chosen += all.map { it.id }
        list()
    }

    /** Used by the screenshot test only. */
    internal fun selectAllForTest() {
        selecting = true
        chosen.clear()
        chosen += shown().map { it.id }
        list()
    }

    private fun loadThumb(item: VaultItem, image: ImageView, placeholder: View) {
        thumbs[item.id]?.let {
            image.setImageBitmap(it)
            placeholder.visibility = View.GONE
            return
        }
        if (music) return
        runCatching {
            worker.execute {
                var bytes = vault.thumb(item)
                if (bytes == null) {
                    val updated = runCatching { vault.backfill(item) }.getOrDefault(item)
                    bytes = vault.thumb(updated)
                }
                val bitmap = bytes?.let { BitmapFactory.decodeByteArray(it, 0, it.size) }
                if (bitmap != null) runOnUiThread {
                    if (!isDestroyed) {
                        thumbs[item.id] = bitmap
                        image.setImageBitmap(bitmap)
                        placeholder.visibility = View.GONE
                    }
                }
            }
        }
    }

    private fun item(item: VaultItem) = LinearLayout(this).apply {
        gravity = Gravity.CENTER_VERTICAL
        setPadding(0, dp(8), 0, dp(8))
        if (selecting) addView(context.checkBox(item.id in chosen, 26).apply {
            (layoutParams as LinearLayout.LayoutParams).marginEnd = dp(12)
        })
        val image = ImageView(context).apply { scaleType = ImageView.ScaleType.CENTER_CROP }
        val placeholder = ImageView(context).apply {
            setImageResource(if (music) R.drawable.ic_nav_music else R.drawable.ic_vault)
        }
        addView(FrameLayout(context).apply {
            background = rounded(Color.parseColor("#29292D"), 10)
            clipToOutline = true
            addView(placeholder, FrameLayout.LayoutParams(dp(36), dp(36), Gravity.CENTER))
            addView(image, FrameLayout.LayoutParams(-1, -1))
            if (!music && item.duration > 0) addView(context.label("\u25B6 ${Logic.time(item.duration)}", 11f).apply {
                setPadding(dp(5), dp(1), dp(5), dp(1))
                background = rounded(Color.parseColor("#B3000000"), 5)
            }, FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.END).apply { setMargins(0, 0, dp(5), dp(7)) })
        }, LinearLayout.LayoutParams(dp(148), dp(88)))
        loadThumb(item, image, placeholder)
        addView(LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), 0, dp(4), 0)
            addView(context.label(item.name, 15f).apply { maxLines = 2; ellipsize = TextUtils.TruncateAt.END })
            val line = listOfNotNull(if (item.height > 0) "${item.height}p" else null, Logic.size(item.size))
            addView(context.label(line.joinToString("  |  "), 12f, MUTED))
        }, LinearLayout.LayoutParams(0, -2, 1f))
        if (!selecting) addView(context.label("\u22EE", 22f, MUTED).apply {
            gravity = Gravity.CENTER
            contentDescription = "Options"
            setOnClickListener { sheet(item) }
        }, LinearLayout.LayoutParams(dp(36), dp(88)))
        setOnClickListener {
            if (selecting) {
                if (!chosen.add(item.id)) chosen.remove(item.id)
                list()
            } else play(item)
        }
        setOnLongClickListener {
            if (selecting) {
                if (!chosen.add(item.id)) chosen.remove(item.id)
                list()
            } else startSelect(item)
            true
        }
    }

    private fun list() {
        clear()
        val items = shown()
        chosen.retainAll(items.map { it.id }.toSet())
        if (selecting) {
            root.addView(LinearLayout(this).apply {
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, dp(4), dp(8), dp(10))
                addView(iconButton(R.drawable.ic_close, "Cancel") { leaveSelect() })
                addView(label("${chosen.size}/${items.size}", 20f).apply {
                    typeface = Typeface.DEFAULT_BOLD
                    gravity = Gravity.CENTER
                }, LinearLayout.LayoutParams(0, -2, 1f))
                addView(FrameLayout(context).apply {
                    contentDescription = "Select all"
                    addView(context.checkBox(items.isNotEmpty() && chosen.size == items.size, 28))
                    setOnClickListener { toggleAll() }
                }, LinearLayout.LayoutParams(dp(28), dp(28)))
            })
        } else {
            root.addView(LinearLayout(this).apply {
                gravity = Gravity.CENTER_VERTICAL
                addView(title("Privacy Folder"), LinearLayout.LayoutParams(0, -2, 1f))
                addView(iconButton(R.drawable.ic_check, "Select") { startSelect(null) })
                addView(iconButton(R.drawable.ic_settings, "Change PIN") { newPin() })
            })
        }
        root.addView(tabs())
        items.forEach { root.addView(item(it)) }
        root.addView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(0, dp(36), 0, 0)
            addView(View(context).apply {
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    gradientType = GradientDrawable.RADIAL_GRADIENT
                    gradientRadius = dp(60).toFloat()
                    colors = intArrayOf(Color.parseColor("#8A8A90"), Color.parseColor("#3A3A40"))
                }
            }, LinearLayout.LayoutParams(dp(110), dp(110)))
            addView(context.label(if (items.isEmpty()) "Nothing here yet. Tap +" else "No more ${if (music) "music" else "video"}",
                14f, MUTED).apply { setPadding(0, dp(16), 0, 0) })
        })
        if (selecting) {
            val picked = items.filter { it.id in chosen }
            fun action(icon: Int, text: String, run: () -> Unit) = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setPadding(0, dp(10), 0, dp(10))
                addView(ImageView(context).apply { setImageResource(icon) }, LinearLayout.LayoutParams(dp(26), dp(26)))
                addView(context.label(text, 12f).apply { gravity = Gravity.CENTER; setPadding(0, dp(4), 0, 0) })
                setOnClickListener { if (picked.isEmpty()) message("Select something first") else run() }
            }
            val actions = LinearLayout(this).apply {
                setBackgroundColor(CARD)
                addView(action(R.drawable.ic_moveout, "Move out") { restoreChosen(picked) }, LinearLayout.LayoutParams(0, -2, 1f))
                addView(action(R.drawable.ic_trash, "Delete") { deleteChosen(picked) }, LinearLayout.LayoutParams(0, -2, 1f))
            }
            frame.addView(actions, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM))
            bar = actions
            return
        }
        val button = ImageView(this).apply {
            setImageResource(R.drawable.ic_plus)
            scaleType = ImageView.ScaleType.CENTER
            contentDescription = "Add"
            background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(ACCENT) }
            elevation = dp(6).toFloat()
            setOnClickListener { pick() }
        }
        frame.addView(button, FrameLayout.LayoutParams(dp(60), dp(60), Gravity.BOTTOM or Gravity.END)
            .apply { setMargins(0, 0, dp(22), dp(26)) })
        fab = button
    }

    private fun deleteChosen(items: List<VaultItem>) {
        AlertDialog.Builder(this).setTitle("Delete ${items.size} ${if (items.size == 1) "file" else "files"}?")
            .setMessage("They are deleted for good and cannot be restored.")
            .setPositiveButton("Delete") { _, _ ->
                items.forEach { vault.remove(it.id) }
                leaveSelect()
            }
            .setNegativeButton("Cancel", null).show()
    }

    private fun restoreChosen(items: List<VaultItem>) {
        selecting = false
        chosen.clear()
        work("Restoring", { progress ->
            items.forEachIndexed { i, it ->
                vault.restoreOriginal(it) { p -> progress((i * 100 + p) / items.size) }
            }
        }) { message("Restored ${items.size} ${if (items.size == 1) "file" else "files"}") }
    }

    private fun play(item: VaultItem) {
        leaving = true
        startActivity(Intent(this, VaultPlayerActivity::class.java).putExtra("id", item.id))
    }

    /** Lists the phone's videos or songs so that several can be picked and moved in at once. */
    private fun pick() {
        val audio = music
        thread {
            val found = mutableListOf<Triple<Uri, String, Long>>()
            val base = if (audio) MediaStore.Audio.Media.EXTERNAL_CONTENT_URI else MediaStore.Video.Media.EXTERNAL_CONTENT_URI
            val error = try {
                contentResolver.query(base, arrayOf(MediaStore.MediaColumns._ID, MediaStore.MediaColumns.DISPLAY_NAME,
                    MediaStore.MediaColumns.SIZE), null, null, "${MediaStore.MediaColumns.DATE_ADDED} DESC")?.use { c ->
                    while (c.moveToNext() && found.size < 300) {
                        found += Triple(ContentUris.withAppendedId(base, c.getLong(0)), c.getString(1) ?: "file", c.getLong(2))
                    }
                }
                null
            } catch (e: SecurityException) {
                "Pehle Video ya Music screen par permission do"
            }
            runOnUiThread {
                when {
                    isDestroyed -> {}
                    error != null -> message(error)
                    found.isEmpty() -> message("Koi file nahi mili")
                    else -> choose(found)
                }
            }
        }
    }

    private fun choose(found: List<Triple<Uri, String, Long>>) {
        val chosen = BooleanArray(found.size)
        AlertDialog.Builder(this).setTitle(if (music) "Gaane chuno" else "Video chuno")
            .setMultiChoiceItems(found.map { "${it.second}  •  ${Logic.size(it.third)}" }.toTypedArray(), chosen) { _, i, on ->
                chosen[i] = on
            }
            .setPositiveButton("Move") { _, _ ->
                val picked = found.filterIndexed { i, _ -> chosen[i] }.map { it.first }
                if (picked.isNotEmpty()) confirmMove(picked)
            }
            .setNegativeButton("Cancel", null).show()
    }

    // ---- menu for one file ----

    private fun sheet(item: VaultItem) {
        val dialog = Dialog(this)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        val radius = dp(20).toFloat()
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                setColor(CARD)
                cornerRadii = floatArrayOf(radius, radius, radius, radius, 0f, 0f, 0f, 0f)
            }
            setPadding(dp(8), dp(14), dp(8), dp(22))
        }
        box.addView(label(item.name, 16f).apply {
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setPadding(dp(16), dp(4), dp(16), dp(10))
        })
        fun action(icon: Int, text: String, run: () -> Unit) = box.addView(LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(54)
            setPadding(dp(16), 0, dp(16), 0)
            addView(ImageView(context).apply { setImageResource(icon) }, LinearLayout.LayoutParams(dp(24), dp(24)))
            addView(context.label(text, 16f).apply { setPadding(dp(18), 0, 0, 0) })
            setOnClickListener { dialog.dismiss(); run() }
        })
        action(R.drawable.ic_play, "Chalao") { play(item) }
        action(R.drawable.ic_moveout, "Move out of Privacy Folder") {
            var folder = ""
            work("Restore ho raha hai", { p -> folder = vault.restoreOriginal(item, p) }) {
                message("Restore ho gaya: $folder")
            }
        }
        action(R.drawable.ic_files, "Jagah chun kar restore") {
            restoring = item
            leaving = true
            create.launch(item.name)
        }
        action(R.drawable.ic_info, "File info") {
            AlertDialog.Builder(this).setTitle(item.name)
                .setMessage("Size: ${Logic.size(item.size)}\nType: ${item.mime}\nPehle ka folder: ${item.folder.ifEmpty { "-" }}")
                .setPositiveButton("OK", null).show()
        }
        action(R.drawable.ic_trash, "Delete") {
            AlertDialog.Builder(this).setTitle("Delete karein?")
                .setMessage("Ye file wapas nahi aayegi.")
                .setPositiveButton("Delete") { _, _ -> vault.remove(item.id); list() }
                .setNegativeButton("Cancel", null).show()
        }
        dialog.setContentView(box)
        dialog.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            setGravity(Gravity.BOTTOM)
            setLayout(-1, -2)
            addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
        dialog.show()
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

    // ---- moving in ----

    private fun moveIn(uris: List<Uri>) {
        val added = mutableListOf<Pair<Uri, VaultItem>>()
        work("Encrypt aur verify ho raha hai", { progress ->
            try {
                uris.forEachIndexed { i, uri ->
                    added += uri to vault.add(uri) { p -> progress((i * 100 + p) / uris.size) }
                }
            } catch (e: Exception) {
                // Nothing is deleted yet, so drop the copies made so far and keep every original.
                added.forEach { vault.remove(it.second.id) }
                throw e
            }
        }) {
            pending.clear()
            pending += added
            if (Build.VERSION.SDK_INT >= 30) {
                leaving = true
                val request = MediaStore.createDeleteRequest(contentResolver, added.map { it.first })
                consent.launch(IntentSenderRequest.Builder(request.intentSender).build())
            } else deleteOriginals()
        }
    }

    private fun deleteOriginals() {
        while (pending.isNotEmpty()) {
            val uri = pending.first().first
            try {
                if (contentResolver.delete(uri, null, null) > 0) pending.removeAt(0) else return keepOriginals()
            } catch (e: SecurityException) {
                if (Build.VERSION.SDK_INT == 29 && e is RecoverableSecurityException) {
                    leaving = true
                    consent.launch(IntentSenderRequest.Builder(e.userAction.actionIntent.intentSender).build())
                    return
                }
                return keepOriginals()
            }
        }
        moved()
    }

    private fun moved() {
        pending.clear()
        message("Vault mein move ho gaya")
        list()
    }

    /** An original could not or should not be deleted: its vault copy is dropped, files already moved stay. */
    private fun keepOriginals() {
        pending.forEach { vault.remove(it.second.id) }
        pending.clear()
        message("Original delete nahi hua, isliye file pehle jaisi hi hai")
        list()
    }
}
