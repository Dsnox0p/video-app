package com.dsnox.aurix

import android.Manifest
import android.app.AlertDialog
import android.app.Dialog
import android.content.ContentUris
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.os.StatFs
import android.provider.MediaStore
import android.provider.Settings
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.Window
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import java.io.File
import java.util.Locale
import java.util.concurrent.ConcurrentLinkedQueue
import kotlin.concurrent.thread

/**
 * Finds junk (cache, recycle folders, temporary files, APKs, thumbnails, archives, empty folders), shows
 * what was found, and deletes only what the user left ticked. APKs and archives start unticked because
 * they may be files the user wants. Finding files outside this app needs "All files access".
 */
class CleanActivity : ComponentActivity() {
    private class Category(val id: String, val name: String, val icon: Int, val tickedAtStart: Boolean) {
        val items = mutableListOf<Junk>()
        val unticked = mutableSetOf<String>()
        var done = false
        var ticked = tickedAtStart
        fun found() = items.sumOf { it.size }
        fun chosen() = if (ticked) items.filter { it.key !in unticked } else emptyList()
    }

    private val categories = listOf(
        Category("cache", "Cache", R.drawable.ic_c_cache, true),
        Category("bin", "Recycle Bin", R.drawable.ic_c_bin, true),
        Category("temp", "Temporary Files", R.drawable.ic_c_temp, true),
        Category("apk", "APK files", R.drawable.ic_c_apk, false),
        Category("thumb", "Thumbnail", R.drawable.ic_c_thumb, true),
        Category("zip", "Compressed files", R.drawable.ic_c_zip, false),
        Category("empty", "Empty folder", R.drawable.ic_c_empty, true),
    )

    private val handler = Handler(Looper.getMainLooper())
    private val queue = ConcurrentLinkedQueue<Pair<String, Junk>>()
    @Volatile private var currentPath = ""
    @Volatile private var fraction = 0f
    @Volatile private var generation = 0
    private var cleaning = false
    private var scannedWithAccess: Boolean? = null
    private var lastLook = ""
    private var scanning = false
    private var freed = -1L
    private var failed = 0
    private var mediaFreed = 0L

    private lateinit var number: TextView
    private lateinit var unit: TextView
    private lateinit var storage: TextView
    private lateinit var strip: FrameLayout
    private lateinit var fill: View
    private lateinit var path: TextView
    private lateinit var rows: LinearLayout
    private lateinit var button: TextView
    private lateinit var bubbles: Bubbles

    private val pump = object : Runnable {
        override fun run() {
            drain()
            refresh()
            if (scanning) handler.postDelayed(this, 150)
        }
    }

    private val legacy = registerForActivityResult(ActivityResultContracts.RequestPermission()) { startScan() }
    private val consent = registerForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) {
        if (it.resultCode == RESULT_OK) freed += mediaFreed
        mediaFreed = 0
        finished()
    }

    /** Soft round bubbles behind the big number, like the PLAYit clean screen. */
    private class Bubbles(context: android.content.Context) : View(context) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val spots = listOf(
            Triple(0.18f, 0.28f, 22), Triple(0.62f, 0.12f, 12), Triple(0.9f, 0.42f, 28),
            Triple(0.08f, 0.7f, 14), Triple(0.47f, 0.8f, 10), Triple(0.78f, 0.86f, 16),
        )
        override fun onDraw(canvas: Canvas) {
            spots.forEachIndexed { i, (x, y, r) ->
                paint.color = Color.argb(if (i % 2 == 0) 70 else 40, 255, 255, 255)
                canvas.drawCircle(width * x, height * y, context.dp(r).toFloat(), paint)
            }
        }
    }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        build()
    }

    override fun onResume() {
        super.onResume()
        // First visit, or back from the "All files access" screen with the permission changed: scan.
        if (!scanning && !cleaning && freed < 0 && scannedWithAccess != hasAllFiles()) startScan()
    }

    override fun onDestroy() {
        super.onDestroy()
        generation++
        handler.removeCallbacks(pump)
    }

    private fun hasAllFiles() =
        if (Build.VERSION.SDK_INT >= 30) Environment.isExternalStorageManager()
        else checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED

    private fun askAllFiles() {
        if (Build.VERSION.SDK_INT >= 30) {
            val own = Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:$packageName"))
            runCatching { startActivity(own) }.onFailure {
                startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
            }
        } else legacy.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
    }

    // ---- screen ----

    private fun build() {
        val theme = Themes.current
        val head = FrameLayout(this).apply {
            background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(Color.parseColor("#0E3B2A"), Color.parseColor("#0A1A14"), theme.bg))
        }
        bubbles = Bubbles(this)
        head.addView(bubbles, FrameLayout.LayoutParams(-1, -1))
        head.addView(iconButton(R.drawable.ic_back, "Back") { finish() },
            FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.START).apply { topMargin = dp(8) })
        head.addView(label("Clean", 20f).apply { typeface = Typeface.DEFAULT_BOLD },
            FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.START).apply { topMargin = dp(20); marginStart = dp(58) })
        number = label("0", 56f, ACCENT).apply { typeface = Typeface.DEFAULT_BOLD; includeFontPadding = false }
        unit = label("MB\nfound", 15f).apply { setPadding(dp(8), 0, 0, 0) }
        head.addView(LinearLayout(this).apply {
            gravity = Gravity.CENTER
            addView(number)
            addView(unit)
        }, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER).apply { topMargin = dp(8) })
        storage = label("", 12f, Color.parseColor("#B8C7BF")).apply { gravity = Gravity.CENTER }
        head.addView(storage, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM).apply { bottomMargin = dp(14) })

        fill = View(this).apply { setBackgroundColor(ACCENT) }
        path = label("", 12f).apply {
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.MIDDLE
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12), 0, dp(12), 0)
        }
        strip = FrameLayout(this).apply {
            setBackgroundColor(Color.parseColor("#26262A"))
            addView(fill, FrameLayout.LayoutParams(0, -1))
            addView(path, FrameLayout.LayoutParams(-1, -1))
        }
        rows = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        button = label("Clean", 18f).apply {
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setOnClickListener { confirm() }
        }
        val foot = FrameLayout(this).apply {
            setBackgroundColor(Color.parseColor("#1C1C1F"))
            setPadding(dp(16), dp(12), dp(16), dp(12))
            addView(button, FrameLayout.LayoutParams(-1, dp(52)))
        }
        themed(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            fitsSystemWindows = true
            addView(head, LinearLayout.LayoutParams(-1, dp(230)))
            addView(strip, LinearLayout.LayoutParams(-1, dp(40)))
            addView(ScrollView(context).apply { addView(rows) }, LinearLayout.LayoutParams(-1, 0, 1f))
            addView(foot)
        })
        showStorage()
        refresh()
    }

    private fun showStorage() {
        @Suppress("DEPRECATION")
        val stat = StatFs(Environment.getExternalStorageDirectory().path)
        val used = 100 - (stat.availableBytes * 100 / stat.totalBytes.coerceAtLeast(1))
        storage.text = "Storage $used% used  \u2022  ${Logic.size(stat.availableBytes)} free"
    }

    /** "159.54" and "MB" for a number of bytes. */
    private fun split(bytes: Long): Pair<String, String> = when {
        bytes >= 1L shl 30 -> String.format(Locale.US, "%.2f", bytes / (1L shl 30).toDouble()) to "GB"
        bytes >= 1L shl 20 -> String.format(Locale.US, "%.2f", bytes / (1L shl 20).toDouble()) to "MB"
        else -> String.format(Locale.US, "%.1f", bytes / 1024.0) to "KB"
    }

    private fun chosenItems() = categories.flatMap { c -> c.chosen().map { c to it } }

    private fun refresh() {
        val success = freed >= 0
        val (value, name) = split(if (success) freed else categories.sumOf { it.found() })
        number.text = value
        unit.text = "$name\n${if (success) "cleaned" else "found"}"
        strip.visibility = if (scanning) View.VISIBLE else View.GONE
        if (scanning) {
            path.text = "Scanning:$currentPath"
            val params = fill.layoutParams as FrameLayout.LayoutParams
            params.width = (strip.width * fraction.coerceIn(0.03f, 1f)).toInt()
            fill.layoutParams = params
        }
        // Rebuild the list only when something in it changed, so the spinners keep turning.
        val look = "$success${hasAllFiles()}$failed" + categories.joinToString { "${it.done}${it.items.size}${it.found()}${it.ticked}${it.unticked.size}" }
        if (look != lastLook) {
            lastLook = look
            rows.removeAllViews()
            if (success) {
                successRows()
            } else {
                if (!hasAllFiles()) rows.addView(permissionCard())
                categories.forEach { rows.addView(row(it)) }
            }
        }
        val chosen = chosenItems()
        val bytes = chosen.sumOf { it.second.size }
        button.isEnabled = !scanning && !cleaning && (success || chosen.isNotEmpty())
        button.text = when {
            success -> "Done"
            cleaning -> "Cleaning\u2026"
            scanning -> "Scanning\u2026"
            chosen.isEmpty() -> "Nothing selected"
            bytes > 0 -> "Clean ${split(bytes).first} ${split(bytes).second}"
            else -> "Clean"
        }
        button.setTextColor(if (button.isEnabled) Color.BLACK else Color.parseColor("#8E8E93"))
        button.background = rounded(if (button.isEnabled) ACCENT else Color.parseColor("#4A4A4E"), 14)
        button.setOnClickListener { if (success) finish() else confirm() }
    }

    private fun permissionCard() = LinearLayout(this).apply {
        gravity = Gravity.CENTER_VERTICAL
        background = rounded(Color.parseColor("#26262A"), 14)
        setPadding(dp(14), dp(12), dp(14), dp(12))
        addView(label("Allow access to all files to find APKs, archives, temporary files and empty folders. " +
            "Without it only Nova Player's cache and the Recycle Bin are checked.", 13f),
            LinearLayout.LayoutParams(0, -2, 1f))
        addView(label("Allow", 15f, ACCENT).apply {
            typeface = Typeface.DEFAULT_BOLD
            setPadding(dp(14), dp(8), 0, dp(8))
            setOnClickListener { askAllFiles() }
        })
        layoutParams = LinearLayout.LayoutParams(-1, -2).apply { setMargins(dp(12), dp(10), dp(12), dp(4)) }
    }

    private fun needsAccess(c: Category) = !hasAllFiles() && c.id != "cache" && c.id != "bin"

    private fun row(c: Category) = LinearLayout(this).apply {
        gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(16), dp(14), dp(16), dp(14))
        addView(ImageView(context).apply { setImageResource(c.icon) }, LinearLayout.LayoutParams(dp(40), dp(40)))
        addView(label(c.name, 18f).apply { setPadding(dp(16), 0, 0, 0) }, LinearLayout.LayoutParams(0, -2, 1f))
        when {
            needsAccess(c) -> addView(label("Needs access", 13f, MUTED))
            !c.done -> addView(ProgressBar(context).apply {
                isIndeterminate = true
                indeterminateTintList = android.content.res.ColorStateList.valueOf(ACCENT)
            }, LinearLayout.LayoutParams(dp(22), dp(22)))
            else -> {
                addView(label(if (c.id == "empty") "${c.items.size}" else Logic.size(c.found()), 14f, MUTED))
                if (c.items.isNotEmpty()) addView(checkBox(c.ticked && c.items.any { it.key !in c.unticked }, 24).apply {
                    (layoutParams as LinearLayout.LayoutParams).marginStart = dp(14)
                    contentDescription = "Select ${c.name}"
                    setOnClickListener {
                        c.ticked = !c.ticked
                        if (c.ticked) c.unticked.clear()
                        refresh()
                    }
                })
            }
        }
        setOnClickListener {
            when {
                needsAccess(c) -> askAllFiles()
                c.done && c.items.isNotEmpty() -> details(c)
            }
        }
    }

    private fun successRows() {
        rows.addView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(0, dp(40), 0, dp(20))
            addView(ImageView(context).apply {
                setImageResource(R.drawable.ic_check)
                scaleType = ImageView.ScaleType.CENTER
                background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(ACCENT) }
                imageTintList = android.content.res.ColorStateList.valueOf(Color.BLACK)
            }, LinearLayout.LayoutParams(dp(84), dp(84)))
            addView(label(if (failed == 0) "Your phone is cleaner" else "Cleaned, but $failed items could not be deleted",
                18f).apply { gravity = Gravity.CENTER; setPadding(dp(24), dp(18), dp(24), 0) })
            addView(label("Scan again", 15f, ACCENT).apply {
                setPadding(dp(20), dp(24), dp(20), dp(10))
                setOnClickListener { freed = -1; startScan() }
            })
        })
    }

    /** The list of what was found in one category, with a tick box for each item and for all of them. */
    private fun details(c: Category) {
        val dialog = Dialog(this)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val shown = c.items.sortedByDescending { it.size }.take(300)
        val master = FrameLayout(this)
        lateinit var draw: () -> Unit
        draw = {
            master.removeAllViews()
            master.addView(checkBox(c.items.all { it.key !in c.unticked } && c.items.isNotEmpty(), 26))
            list.removeAllViews()
            shown.forEach { j ->
                list.addView(LinearLayout(this).apply {
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(dp(4), dp(8), dp(4), dp(8))
                    addView(LinearLayout(context).apply {
                        orientation = LinearLayout.VERTICAL
                        addView(label(j.name, 15f).apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.MIDDLE })
                        addView(label(if (j.uri != null) "Recycle Bin" else j.path.removePrefix(
                            Environment.getExternalStorageDirectory().path + "/"), 11f, MUTED).apply {
                            maxLines = 1
                            ellipsize = TextUtils.TruncateAt.MIDDLE
                        })
                    }, LinearLayout.LayoutParams(0, -2, 1f))
                    if (c.id != "empty") addView(label(Logic.size(j.size), 12f, MUTED).apply { setPadding(dp(8), 0, dp(10), 0) })
                    addView(checkBox(j.key !in c.unticked, 24))
                    setOnClickListener {
                        if (!c.unticked.add(j.key)) c.unticked.remove(j.key)
                        c.ticked = c.items.any { it.key !in c.unticked }
                        draw()
                    }
                })
            }
            if (c.items.size > shown.size) list.addView(label("+ ${c.items.size - shown.size} more", 13f, MUTED).apply {
                setPadding(dp(4), dp(8), 0, dp(8))
            })
        }
        draw()
        master.setOnClickListener {
            val everything = c.items.all { it.key !in c.unticked }
            c.unticked.clear()
            if (everything) c.unticked.addAll(c.items.map { it.key })
            c.ticked = !everything
            draw()
        }
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(Color.parseColor("#2A2A2D"), 18)
            setPadding(dp(16), dp(14), dp(16), dp(10))
            addView(LinearLayout(context).apply {
                gravity = Gravity.CENTER_VERTICAL
                addView(label(c.name, 19f).apply { typeface = Typeface.DEFAULT_BOLD }, LinearLayout.LayoutParams(0, -2, 1f))
                addView(master, LinearLayout.LayoutParams(dp(26), dp(26)))
            })
            addView(ScrollView(context).apply { addView(list) },
                LinearLayout.LayoutParams(-1, (resources.displayMetrics.heightPixels * 0.55f).toInt()).apply { topMargin = dp(8) })
            addView(label("OK", 16f, ACCENT).apply {
                typeface = Typeface.DEFAULT_BOLD
                gravity = Gravity.CENTER
                setPadding(0, dp(12), 0, dp(6))
                setOnClickListener { dialog.dismiss(); refresh() }
            })
        }
        dialog.setContentView(box)
        dialog.setOnDismissListener { refresh() }
        dialog.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            setLayout((resources.displayMetrics.widthPixels * 0.92f).toInt().coerceAtMost(dp(520)), -2)
        }
        dialog.show()
    }

    // ---- scanning ----

    private fun drain() {
        while (true) {
            val (id, junk) = queue.poll() ?: break
            categories.firstOrNull { it.id == id }?.items?.add(junk)
        }
    }

    private fun startScan() {
        val mine = ++generation
        scannedWithAccess = hasAllFiles()
        lastLook = ""
        categories.forEach { it.items.clear(); it.unticked.clear(); it.done = false; it.ticked = it.tickedAtStart }
        queue.clear()
        scanning = true
        freed = -1
        failed = 0
        currentPath = ""
        fraction = 0f
        showStorage()
        handler.removeCallbacks(pump)
        handler.post(pump)
        thread {
            val stale = { mine != generation }
            runCatching {
                // This app's own cache.
                listOfNotNull(cacheDir, externalCacheDir).forEach { dir ->
                    val size = JunkScanner.sizeOf(dir)
                    if (size > 0) queue.add("cache" to Junk(dir.path, size, kind = Junk.Kind.DIR))
                }
                runOnUiThread { if (!stale()) categories.first { it.id == "cache" }.done = true }
                trashed().forEach { queue.add("bin" to it) }
                if (hasAllFiles() && !stale()) {
                    JunkScanner(Environment.getExternalStorageDirectory()).scan(stale,
                        { dir, part -> currentPath = dir; if (part >= 0) fraction = part },
                        { id, junk -> queue.add(id to junk) })
                }
            }
            runOnUiThread {
                if (!stale()) {
                    drain()
                    scanning = false
                    categories.forEach { it.done = true }
                    refresh()
                }
            }
        }
    }

    /** Videos and files in the phone's own Recycle Bin (Android 11 and newer). */
    private fun trashed(): List<Junk> {
        if (Build.VERSION.SDK_INT < 30) return emptyList()
        val found = mutableListOf<Junk>()
        runCatching {
            val args = Bundle().apply { putInt(MediaStore.QUERY_ARG_MATCH_TRASHED, MediaStore.MATCH_ONLY) }
            val base = MediaStore.Files.getContentUri("external")
            contentResolver.query(base, arrayOf(MediaStore.Files.FileColumns._ID,
                MediaStore.Files.FileColumns.DISPLAY_NAME, MediaStore.Files.FileColumns.SIZE), args, null)?.use {
                while (it.moveToNext()) {
                    found += Junk(it.getString(1) ?: "file", it.getLong(2),
                        ContentUris.withAppendedId(base, it.getLong(0)).toString(), Junk.Kind.MEDIA)
                }
            }
        }
        return found
    }

    // ---- cleaning ----

    private fun confirm() {
        val chosen = chosenItems()
        if (chosen.isEmpty()) return
        val bytes = chosen.sumOf { it.second.size }
        AlertDialog.Builder(this).setTitle("Delete ${chosen.size} items?")
            .setMessage("${Logic.size(bytes)} will be deleted for good. It cannot be undone." +
                if (chosen.any { it.first.id == "apk" || it.first.id == "zip" }) "\n\nAPK and compressed files may be files you still want." else "")
            .setPositiveButton(I18n.tr("Delete")) { _, _ -> clean(chosen) }
            .setNegativeButton(I18n.tr("Cancel"), null).show()
    }

    /** Only files inside shared storage (but not other apps' Android folders) or this app's own cache may be deleted. */
    private fun allowed(file: File): Boolean {
        val real = runCatching { file.canonicalPath }.getOrNull() ?: return false
        fun under(dir: File?) = dir != null &&
            runCatching { dir.canonicalPath }.getOrNull()?.let { real == it || real.startsWith("$it/") } == true
        if (under(cacheDir) || under(externalCacheDir)) return true
        val shared = Environment.getExternalStorageDirectory()
        return under(shared) && !under(File(shared, "Android"))
    }

    private fun clean(chosen: List<Pair<Category, Junk>>) {
        cleaning = true
        refresh()
        thread {
            var bytes = 0L
            var bad = 0
            val media = mutableListOf<Uri>()
            var mediaBytes = 0L
            chosen.forEach { (category, junk) ->
                if (junk.uri != null) {
                    media += Uri.parse(junk.uri)
                    mediaBytes += junk.size
                    return@forEach
                }
                val file = File(junk.path)
                val ok = runCatching {
                    when {
                        !allowed(file) -> false
                        category.id == "cache" -> {
                            file.listFiles()?.forEach { it.deleteRecursively() }
                            true
                        }
                        junk.kind == Junk.Kind.EMPTY_DIR ->
                            // Make sure only empty folders are below it before deleting the lot.
                            file.walkTopDown().none { it.isFile } && file.deleteRecursively()
                        junk.kind == Junk.Kind.DIR -> file.deleteRecursively()
                        else -> !file.exists() || file.delete()
                    }
                }.getOrDefault(false)
                if (ok) bytes += junk.size else bad++
            }
            runOnUiThread {
                cleaning = false
                freed = bytes
                failed = bad
                coil.Coil.imageLoader(this).memoryCache?.clear()
                if (media.isNotEmpty() && Build.VERSION.SDK_INT >= 30) {
                    mediaFreed = mediaBytes
                    runCatching {
                        consent.launch(IntentSenderRequest.Builder(
                            MediaStore.createDeleteRequest(contentResolver, media).intentSender).build())
                    }.onFailure { failed += media.size; mediaFreed = 0; finished() }
                } else finished()
            }
        }
    }

    private fun finished() {
        showStorage()
        refresh()
    }
}
