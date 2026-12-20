package com.dsnox.aurix

import android.app.AlertDialog
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.os.StatFs
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import android.text.Editable
import android.text.TextWatcher
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import java.text.DateFormat
import java.util.Date
import kotlin.concurrent.thread

private class Doc(val id: String, val name: String, val mime: String, val size: Long, val modified: Long) {
    val isFolder get() = mime == Document.MIME_TYPE_DIR
}

/** Browses a folder the user grants through Android's system folder picker. */
class FilesActivity : ComponentActivity() {
    private var tree: Uri? = null
    private val path = mutableListOf<Pair<String, String>>() // id to name
    private var docs = listOf<Doc>()
    private var sort = 0
    private var filter = 0
    private val sorts = arrayOf("Name", "Size", "Date")
    private val filters = arrayOf("Sab", "Video", "Audio", "Image")
    private lateinit var search: EditText
    private lateinit var list: LinearLayout
    private var generation = 0

    private val pick = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            contentResolver.takePersistableUriPermission(uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
            getSharedPreferences("files", MODE_PRIVATE).edit().putString("tree", uri.toString()).apply()
            openTree(uri)
        }
    }

    private val back = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() {
            path.removeAt(path.lastIndex)
            load()
        }
    }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        val content = column()
        content.addView(title("File manager"))
        @Suppress("DEPRECATION")
        val stat = StatFs(Environment.getExternalStorageDirectory().path)
        content.addView(note("Storage: ${Logic.size(stat.totalBytes - stat.availableBytes)} bhara, " +
            "${Logic.size(stat.availableBytes)} khali, kul ${Logic.size(stat.totalBytes)}"))
        content.addView(button("Choose folder") { pick.launch(null) })
        content.addView(button("Sort / Filter") { options() })
        search = EditText(this).apply {
            hint = I18n.tr("Search in this folder (including subfolders)")
            setSingleLine()
            setTextColor(TEXT)
            setHintTextColor(MUTED)
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = load()
                override fun afterTextChanged(s: Editable?) {}
            })
        }
        content.addView(search)
        list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        content.addView(list)
        themed(ScrollView(this).apply { fitsSystemWindows = true; addView(content) })
        onBackPressedDispatcher.addCallback(this, back)
        getSharedPreferences("files", MODE_PRIVATE).getString("tree", null)?.let { openTree(Uri.parse(it)) }
    }

    private fun openTree(uri: Uri) {
        tree = uri
        path.clear()
        path += DocumentsContract.getTreeDocumentId(uri) to "Folder"
        load()
    }

    private fun children(root: Uri, id: String): List<Doc> {
        val uri = DocumentsContract.buildChildDocumentsUriUsingTree(root, id)
        val columns = arrayOf(Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME,
            Document.COLUMN_MIME_TYPE, Document.COLUMN_SIZE, Document.COLUMN_LAST_MODIFIED)
        val found = mutableListOf<Doc>()
        contentResolver.query(uri, columns, null, null, null)?.use {
            while (it.moveToNext()) {
                found += Doc(it.getString(0), it.getString(1) ?: "?", it.getString(2) ?: "",
                    it.getLong(3), it.getLong(4))
            }
        }
        return found
    }

    private fun load() {
        val root = tree ?: return
        val start = path.last().first
        val query = search.text.toString().trim()
        val mine = ++generation
        back.isEnabled = path.size > 1
        thread {
            val result = runCatching {
                if (query.isEmpty()) children(root, start) else {
                    val found = mutableListOf<Doc>()
                    val queue = ArrayDeque(listOf(start))
                    var visited = 0
                    while (queue.isNotEmpty() && visited++ < 500 && found.size < 300 && mine == generation) {
                        children(root, queue.removeFirst()).forEach {
                            if (it.name.contains(query, true)) found += it
                            if (it.isFolder) queue.add(it.id)
                        }
                    }
                    found
                }
            }
            runOnUiThread {
                if (mine == generation && !isDestroyed) {
                    docs = result.getOrDefault(emptyList())
                    if (result.isFailure) message("Could not open the folder, choose again")
                    render()
                }
            }
        }
    }

    private fun render() {
        list.removeAllViews()
        val shown = docs.filter {
            filter == 0 || it.isFolder || it.mime.startsWith(filters[filter].lowercase() + "/")
        }
        val sorted = when (sort) {
            1 -> shown.sortedByDescending { it.size }
            2 -> shown.sortedByDescending { it.modified }
            else -> shown.sortedBy { it.name.lowercase() }
        }.sortedByDescending { it.isFolder }
        list.addView(note("${path.joinToString(" / ") { it.second }}  •  ${sorted.size} items"))
        sorted.take(500).forEach { doc ->
            val text = if (doc.isFolder) "📁 ${doc.name}" else "📄 ${doc.name}\n${Logic.size(doc.size)}"
            list.addView(button(text) {
                if (doc.isFolder) {
                    path += doc.id to doc.name
                    if (search.text.isEmpty()) load() else search.setText("")
                } else actions(doc)
            }.apply { setOnLongClickListener { actions(doc); true } })
        }
    }

    private fun options() {
        AlertDialog.Builder(this).setTitle("Sort: ${sorts[sort]}, Filter: ${filters[filter]}")
            .setItems((sorts.map { "Sort: $it" } + filters.map { "Filter: $it" }).toTypedArray()) { _, i ->
                if (i < sorts.size) sort = i else filter = i - sorts.size
                render()
            }.show()
    }

    private fun actions(doc: Doc) {
        val root = tree ?: return
        val uri = DocumentsContract.buildDocumentUriUsingTree(root, doc.id)
        AlertDialog.Builder(this).setTitle(doc.name)
            .setItems(arrayOf("Kholo", "Share", "Rename", "Delete", "Details")) { _, i ->
                runCatching {
                    when (i) {
                        0 -> startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, doc.mime)
                            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
                        1 -> startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType(doc.mime)
                            .putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), "Share"))
                        2 -> rename(doc, uri)
                        3 -> delete(doc, uri)
                        else -> details(doc)
                    }
                }.onFailure { message("That did not work") }
            }.show()
    }

    private fun rename(doc: Doc, uri: Uri) {
        val input = EditText(this).apply { setText(doc.name) }
        AlertDialog.Builder(this).setTitle(I18n.tr("Rename")).setView(input)
            .setPositiveButton(I18n.tr("Save")) { _, _ ->
                val name = input.text.toString().trim()
                if (name.isEmpty() || name.contains('/')) message("This name is not allowed")
                else runCatching { checkNotNull(DocumentsContract.renameDocument(contentResolver, uri, name)) }
                    .onSuccess { load() }.onFailure { message("Could not rename") }
            }.setNegativeButton(I18n.tr("Cancel"), null).show()
    }

    private fun delete(doc: Doc, uri: Uri) {
        AlertDialog.Builder(this).setTitle(I18n.tr("Delete?"))
            .setMessage(doc.name + if (doc.isFolder) "\nAll files inside will be deleted too." else "")
            .setPositiveButton(I18n.tr("Delete")) { _, _ ->
                val done = runCatching { DocumentsContract.deleteDocument(contentResolver, uri) }.getOrDefault(false)
                if (done) load() else message("Could not delete")
            }.setNegativeButton(I18n.tr("Cancel"), null).show()
    }

    private fun details(doc: Doc) {
        AlertDialog.Builder(this).setTitle(I18n.tr("Details"))
            .setMessage("Naam: ${doc.name}\nType: ${doc.mime}\nSize: ${Logic.size(doc.size)}\nBadla: " +
                DateFormat.getDateTimeInstance().format(Date(doc.modified)))
            .setPositiveButton(I18n.tr("OK"), null).show()
    }
}
