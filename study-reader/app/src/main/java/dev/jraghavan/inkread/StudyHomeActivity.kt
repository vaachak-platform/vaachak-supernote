/* SPDX-License-Identifier: AGPL-3.0-only */
package dev.jraghavan.inkread

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.io.File

/** Transitional offline launcher. Reader shell and native engine retain upstream JNI identities. */
class StudyHomeActivity : Activity() {
    private val titles by lazy { getSharedPreferences("study_titles", MODE_PRIVATE) }
    private val links by lazy { getSharedPreferences("study_links", MODE_PRIVATE) }
    private var busy = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.decorView.setBackgroundColor(Color.WHITE)
    }

    override fun onResume() {
        super.onResume()
        showLibrary()
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    private fun label(value: String, size: Float) = TextView(this).apply {
        text = value
        textSize = size
        setTextColor(Color.BLACK)
        setPadding(0, dp(12), 0, dp(8))
    }

    private fun action(value: String, onClick: () -> Unit) = Button(this).apply {
        text = value
        textSize = 20f
        isAllCaps = false
        minHeight = dp(60)
        setOnClickListener { if (!busy) onClick() }
    }

    private fun title(file: File): String = titles.getString(file.name, null)
        ?: Books.metaTitle(this, file.name) ?: file.nameWithoutExtension

    private fun showLibrary() {
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(20), dp(24), dp(24))
            setBackgroundColor(Color.WHITE)
        }
        column.addView(label("Vaachak Study — Reader V2", 30f))
        column.addView(label("Development candidate · Offline · InkRead-derived reader", 17f))
        column.addView(action("Import PDF / EPUB") { openPicker() })
        column.addView(action("New notebook") { nameNotebook(null) })
        val files = Books.list(this).filter { it.extension in setOf("pdf", "epub") }
        val books = files.filterNot { it.name.startsWith("notebook-") }
        val notes = files.filter { it.name.startsWith("notebook-") }
        column.addView(label("Library", 24f))
        if (books.isEmpty()) column.addView(label("No imported books", 17f))
        books.forEach { file ->
            column.addView(action(title(file)) { open(file) })
            column.addView(action("New linked notebook") { nameNotebook(file) })
        }
        column.addView(label("Notebooks", 24f))
        if (notes.isEmpty()) column.addView(label("No notebooks", 17f))
        notes.forEach { file ->
            column.addView(action(title(file)) { open(file) })
            val source = links.getString(file.name, null)?.let { id -> books.find { it.name == id } }
            if (source != null) column.addView(action("Return to ${title(source)}") { open(source) })
        }
        column.addView(label("Reader foundation: InkRead (AGPL-3.0-only). See bundled source and notices.", 17f))
        setContentView(ScrollView(this).apply { addView(column, ViewGroup.LayoutParams(-1, -2)) })
    }

    private fun openPicker() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
            putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("application/pdf", "application/epub+zip", "application/octet-stream"))
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        try { startActivityForResult(intent, PICK) }
        catch (e: android.content.ActivityNotFoundException) { message("No file picker available") }
    }

    @Deprecated("Activity result callback retained for API 27 platform-only shell")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != PICK || resultCode != RESULT_OK) return
        val uri = data?.data ?: return
        runFileWork {
            val file = Books.importFrom(this, uri) ?: error("Cannot import this publication")
            file
        }
    }

    private fun nameNotebook(source: File?) {
        val field = EditText(this).apply { hint = "Notebook title"; textSize = 20f; setSingleLine(true) }
        AlertDialog.Builder(this).setTitle(if (source == null) "New notebook" else "Notebook linked to ${title(source)}")
            .setView(field).setNegativeButton("Cancel", null).setPositiveButton("Create") { _, _ ->
                val title = field.text.toString().trim().take(100)
                if (title.isEmpty()) message("Enter a notebook title") else runFileWork {
                    val file = StudyFiles.createNotebook(Books.dir(this), NOTE_PAGES)
                    if (!titles.edit().putString(file.name, title).commit()) error("Title could not be saved")
                    if (source != null && !links.edit().putString(file.name, source.name).commit()) error("Link could not be saved")
                    file
                }
            }.show()
    }

    private fun runFileWork(work: () -> File) {
        busy = true
        Thread {
            val result = runCatching(work)
            runOnUiThread {
                busy = false
                if (!isFinishing && !isDestroyed) {
                    showLibrary()
                    result.onSuccess { open(it) }.onFailure { message("Operation failed; existing books retained") }
                }
            }
        }.start()
    }

    private fun open(file: File) {
        if (!file.isFile || file.canonicalFile.parentFile != Books.dir(this).canonicalFile) {
            message("Document unavailable")
            return
        }
        startActivity(Intent(this, ReaderActivity::class.java)
            .putExtra(ReaderActivity.EXTRA_BOOK_PATH, file.absolutePath)
            .putExtra(ReaderActivity.EXTRA_BOOK_ID, file.name))
    }

    private fun message(value: String) = Toast.makeText(this, value, Toast.LENGTH_LONG).show()

    private companion object {
        const val PICK = 120
        const val NOTE_PAGES = 20
    }
}
