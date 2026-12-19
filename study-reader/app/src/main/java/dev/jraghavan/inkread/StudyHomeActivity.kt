/* SPDX-License-Identifier: AGPL-3.0-only */
package dev.jraghavan.inkread

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.*
import java.io.File
import java.util.concurrent.Executors
import org.vaachak.study.core.ReaderEdition
import org.vaachak.study.core.ReaderSourceAnchor
import org.vaachak.study.core.vault.*

/** Native, monochrome, non-animated Study shell. Reader and live-ink path are unchanged. */
class StudyHomeActivity : Activity() {
    private val titles get() = StudyWorkspace.prefs(this, "study_titles")
    private var recoveredTitles = emptyMap<String, String>()
    private val links get() = StudyWorkspace.prefs(this, "study_links")
    private val settings by lazy { getSharedPreferences("study_ui", MODE_PRIVATE) }
    private val notebookStore get() = StudyNotebookStore(Books.dir(this), File(StudyWorkspace.root(this), "study-notebook-meta"))
    private var notebookMetadata = emptyMap<String, StudyNotebookStore.Record>()
    internal val store get() = LocalLearningStore(File(StudyWorkspace.root(this), "study-learning/v1.bin"), AndroidLearningKey).also { check(allowed()) }
    private var loadedRoot: File? = null
    @Volatile private var unlocked = false
    private var credentialRequest = false
    private var credentialDisable = false
    private val lockEnabled get() = settings.getBoolean("credential_lock", false)
    private fun allowed() = !lockEnabled || unlocked
    internal val learning by lazy { StudyLearningUi(this) }
    internal var data = LearningSnapshot(emptyList())
        private set
    private var files = emptyList<File>()
    private var recent: String? = null
    private var page = "Home"
    private var busy = false
    private var loaded = false
    internal var foreground = false
        private set
    private var filter = "All"
    private var query = ""
    private var libraryQuery = ""
    private var notebookQuery = ""
    private var sortRecent = false
    internal var readerExcerpt: StudyExcerpt? = null
        private set
    internal fun discardReaderExcerpt() { readerExcerpt = null }
    private var offset = 0
    internal lateinit var body: LinearLayout
        private set
    internal val extra get() = settings.getBoolean("extra_large", false)
    internal val now get() = System.currentTimeMillis()
    internal val books get() = files.filterNot { it.name.startsWith("notebook-") }
    internal val notes get() = files.filter { it.name.startsWith("notebook-") }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.decorView.setBackgroundColor(Color.WHITE)
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN)
        if (!settings.getBoolean("reader_defaults_set", false)) {
            DisplayPrefs(this).uiScale = 1.3f
            DisplayPrefs(this).fullRefreshEvery = 5
            settings.edit().putBoolean("reader_defaults_set", true).apply()
        }
        shell("Vaachak Study", true); label("Opening local study workspace…")
    }
    override fun onResume() {
        super.onResume(); foreground = true
        if (lockEnabled && getSystemService(android.app.KeyguardManager::class.java)?.isDeviceSecure != true) unlocked = false
        if (allowed()) refresh() else showLocked()
    }
    override fun onPause() { foreground = false; learning.pause(); super.onPause() }
    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (loaded && !busy && allowed()) render()
    }
    @Deprecated("Platform back callback retained for Android API 27")
    override fun onBackPressed() {
        if (busy) return
        if (!allowed()) { super.onBackPressed(); return }
        if (learning.back()) return
        if (page != "Home") navigate("Home") else super.onBackPressed()
    }
    internal fun dp(n: Int) = (n * resources.displayMetrics.density).toInt()
    internal fun title(file: File): String = notebookMetadata[file.name]?.title ?: titles.getString(file.name, null)
        ?: recoveredTitles[file.name] ?: Books.metaTitle(this, file.name) ?: file.nameWithoutExtension
    internal fun message(value: String) { Toast.makeText(this, value, Toast.LENGTH_LONG).show() }
    internal fun label(value: String, size: Float = 20f, strong: Boolean = false): TextView = TextView(this).apply {
        text = value; textSize = size * if (extra) 1.2f else 1f
        setTextColor(Color.BLACK); setLineSpacing(dp(4).toFloat(), 1f)
        if (strong) {
            setTypeface(null, Typeface.BOLD)
            if (android.os.Build.VERSION.SDK_INT >= 28) isAccessibilityHeading = true
        }
        setPadding(0, dp(9), 0, dp(8)); body.addView(this)
    }
    private fun button(value: String, active: Boolean = false, onClick: () -> Unit): Button = Button(this).apply {
        text = value; textSize = if (extra) 24f else 20f; isAllCaps = false
        minHeight = dp(60); minWidth = dp(56); isSelected = active; setTextColor(if (active) Color.WHITE else Color.BLACK)
        background = GradientDrawable().apply {
            setColor(if (active) Color.BLACK else Color.WHITE); setStroke(dp(1).coerceAtLeast(1), Color.BLACK)
            cornerRadius = dp(3).toFloat()
        }
        setPadding(dp(12), dp(8), dp(12), dp(8)); setOnClickListener { if (!busy && (allowed() || value == "Unlock with device credential")) onClick() }
    }
    internal fun action(value: String, active: Boolean = false, onClick: () -> Unit) {
        body.addView(button(value, active, onClick), LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(9) })
    }
    private fun column() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(Color.WHITE) }
    internal fun shell(heading: String, focus: Boolean = false) {
        val root = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setBackgroundColor(Color.WHITE) }
        val wide = resources.configuration.screenWidthDp >= 600
        val main = column()
        val sections = listOf("Home", "Library", "Notebooks", "Flashcards", "Practice", "Exams", "Tutor", "Planner", "Settings")
        if (!focus) {
            val nav = LinearLayout(this).apply { orientation = if (wide) LinearLayout.VERTICAL else LinearLayout.HORIZONTAL; setPadding(dp(8),dp(8),dp(8),dp(8)) }
            sections.forEach { name -> nav.addView(button(name, page == name) { navigate(name) }, LinearLayout.LayoutParams(if (wide) -1 else -2, -2).apply { bottomMargin = dp(6); marginEnd = dp(6) }) }
            if (wide) root.addView(ScrollView(this).apply { addView(nav) }, LinearLayout.LayoutParams(dp(if (extra) 210 else 174), -1))
            else main.addView(HorizontalScrollView(this).apply { addView(nav) }, LinearLayout.LayoutParams(-1, -2))
        }
        val header = TextView(this).apply { text = heading; textSize = if (extra) 38f else 32f; setTextColor(Color.BLACK); setTypeface(null,Typeface.BOLD); setPadding(dp(24),dp(18),dp(24),dp(12)); if (android.os.Build.VERSION.SDK_INT >= 28) isAccessibilityHeading = true }
        main.addView(header)
        body = column().apply { setPadding(dp(24),dp(6),dp(24),dp(24)); isFocusableInTouchMode = true }
        main.addView(ScrollView(this).apply { addView(body, ViewGroup.LayoutParams(-1,-2)) }, LinearLayout.LayoutParams(-1,0,1f))
        root.addView(main, LinearLayout.LayoutParams(0,-1,1f)); setContentView(root); body.requestFocus()
    }
    internal fun navigate(to: String) {
        if (busy) return
        if (page == "Library") libraryQuery = query else if (page == "Notebooks") notebookQuery = query
        learning.resetFocus(); page = to; offset = 0
        query = if (to == "Notebooks") notebookQuery else if (to == "Library") libraryQuery else ""
        render()
    }
    private fun render() {
        if (!allowed()) { showLocked(); return }
        if (!loaded) return
        if (learning.renderFocus()) return
        shell(if (page == "Home") "Vaachak Study" else page)
        when (page) {
            "Home" -> home()
            "Library" -> library(false)
            "Notebooks" -> library(true)
            "Settings" -> preferences()
            else -> learning.render(page)
        }
    }
    internal fun redraw() = render()
    private fun home() {
        label("Continue reading",24f,true)
        val last = books.firstOrNull { it.name == recent }
        if (last != null) action("${title(last)} · ${Books.progress(this,last.name)}%") { open(last) }
        else label("Import a publication to begin.")
        val due = data.due(now).size
        label("Today's study",24f,true)
        action("$due due cards") { navigate("Flashcards") }
        action("Daily learning plan") { navigate("Planner") }
        label("Recent notebooks",24f,true)
        notes.sortedByDescending { Books.lastOpened(this,it.name) }.take(3).forEach { file -> action(title(file)) { open(file) } }
        action("Import PDF / EPUB") { openPicker(PICK_BOOK) }
        action("New notebook") { nameNotebook(null) }
        label("${data.reviews.size} reviews · ${data.attempts.size} practice attempts · ${data.examHeaders().size} exams",17f)
    }
    private fun library(notebooks: Boolean) {
        action(if (notebooks) "New notebook" else "Import PDF / EPUB") { if (notebooks) nameNotebook(null) else openPicker(PICK_BOOK) }
        action(if (query.isBlank()) "Search" else "Search: $query") { fields("Search", listOf("Title" to query)) { query = it[0]; offset=0; render() } }
        if (query.isNotBlank()) action("Clear search") { query=""; offset=0; render() }
        if (!notebooks) action("Format: $filter") { choose("Publication format",listOf("All","PDF","EPUB")) { filter=listOf("All","PDF","EPUB")[it]; offset=0; render() } }
        action(if (sortRecent) "Sort: Recently opened" else "Sort: Title") { sortRecent = !sortRecent; offset = 0; render() }
        val matches = (if (notebooks) notes else books).filter { title(it).contains(query,true) && (notebooks || filter=="All" || it.extension.equals(filter,true)) }
        val byTitle = compareBy<File> { title(it).lowercase(java.util.Locale.ROOT) }.thenBy { it.name }
        val rows = if (sortRecent) matches.sortedWith(compareByDescending<File> { Books.lastOpened(this,it.name) }.then(byTitle)) else matches.sortedWith(byTitle)
        offset = StudyLibraryWindow.offset(offset, rows.size)
        label("${rows.size} ${if(notebooks) "notebooks" else "publications"}",17f)
        if (rows.isEmpty()) label(if (query.isBlank() && (notebooks || filter == "All")) "No items yet." else "No matching items. Change the filter or search.")
        else label("Showing ${offset + 1}–${minOf(offset + StudyLibraryWindow.SIZE, rows.size)} of ${rows.size}",17f)
        rows.drop(offset).take(StudyLibraryWindow.SIZE).forEach { file ->
            label(title(file),24f,true)
            action(if (notebooks) "Open notebook" else "Read · ${Books.progress(this,file.name)}%") { open(file) }
            action("Rename") { fields("Rename",listOf("Title" to title(file))) { values ->
                val value=values[0].trim().take(100); if(value.isBlank()) message("Enter a title") else work({
                    if (notebooks) {
                        val prior=notebookMetadata[file.name]
                        notebookStore.write(file.name,StudyNotebookStore.Record(value,prior?.sourceId ?: links.getString(file.name,null),prior?.target))
                    } else check(titles.edit().putString(file.name,value).commit())
                }) { refresh() }
            } }
            if (!notebooks) {
                action("New linked notebook") { nameNotebook(file) }
                if (file.extension == "epub") action("Inspect saved layout ink") {
                    work({ StudyInkInventory.inspect(file) }) { partitions ->
                        val summary = if (partitions.isEmpty()) "No saved page files found." else
                            partitions.joinToString("\n") { "${it.layout}: ${it.pageFiles} page files" }
                        AlertDialog.Builder(this).setTitle("Preserved ink partitions")
                            .setMessage(summary + "\n\nPage files are not a verified mapping to the current layout. Nothing was moved, decoded or deleted.")
                            .setPositiveButton("Close", null).show()
                    }
                }
            }
            else (notebookMetadata[file.name]?.sourceId ?: links.getString(file.name,null))?.let { id ->
                val source=books.firstOrNull { it.name==id }
                if(source==null) label("Linked publication unavailable",17f) else action("Return to ${title(source)}") { open(source, notebookMetadata[file.name]?.target) }
            }
        }
        if(offset>0) action("Previous 12") { offset=(offset-12).coerceAtLeast(0); render() }
        if(offset+12<rows.size) action("Next 12") { offset+=12; render() }
    }
    private fun preferences() {
        label("Appearance",24f,true)
        action(if(extra) "Typography: Extra large" else "Typography: Standard") {
            settings.edit().putBoolean("extra_large",!extra).apply(); render()
        }
        val prefs=DisplayPrefs(this)
        action("Reader controls: ${DisplayPrefs.uiScaleLabel(prefs.uiScale)}") {
            choose("Reader control size",listOf("Large","Extra large","Largest")) { prefs.uiScale=listOf(1.15f,1.3f,1.5f)[it]; render() }
        }
        action(if (prefs.fullRefreshEvery == 0) "Full refresh: Manual only" else "Full refresh every ${prefs.fullRefreshEvery} pages") {
            choose("Reader refresh cadence",listOf("Manual only","3 pages","5 pages","10 pages")) { prefs.fullRefreshEvery=listOf(0,3,5,10)[it]; render() }
        }
        action(if (prefs.precisionErase) "Eraser: Precision" else "Eraser: Whole stroke") {
            prefs.precisionErase = !prefs.precisionErase; render()
        }
        action("EPUB text size: ${(prefs.textScale * 100).toInt()}%") {
            choose("EPUB text size (applies on reopen; ink is layout-specific)", DisplayPrefs.TEXT_SCALES.map { "${(it * 100).toInt()}%" }) {
                prefs.textScale = DisplayPrefs.TEXT_SCALES[it]; render()
            }
        }
        label("EPUB annotations are separate for each layout. Older unbound ink is kept, not automatically relocated.",17f)
        label("Data recovery",24f,true)
        if (lockEnabled) {
            action("Lock workspace now") { unlocked = false; showLocked() }
            action("Disable credential workspace lock") {
                confirm("Remove the optional Study shell lock after confirming the device credential. Learning encryption remains enabled.") { requestCredential(disable = true) }
            }
        } else action("Enable device-credential workspace lock") {
            confirm("Require the device screen-lock credential when this Study shell starts or is explicitly locked. This is an app access gate, not a credential-bound encryption key. It does not lock a reader already open or automatically lock when backgrounded.") { requestCredential() }
        }
        action("Export encrypted workspace content") {
            confirm("Back up books, native ink files, notebook metadata and protected learning data. Close the reader first. Reader positions, bookmarks, fonts and settings are not included. Export uses extra private storage; select a trusted local provider.") { workspacePicker(true) }
        }
        action("Restore encrypted workspace content") {
            confirm("Restore only into a fresh workspace. Existing documents, metadata, learning data and reader state are never replaced. Legacy databases and detached raw settings are not supported.") { workspacePicker(false) }
        }
        action("Inspect interrupted workspace staging") {
            work({ WorkspaceAccess.recovery { WorkspaceRecovery(filesDir, AndroidLearningKey).stagedCount() } }) { count -> message("Interrupted staging directories: $count. None activated or deleted.") }
        }
        action("Inspect orphan notebook records") {
            work({ notebookStore.orphanCount() }) { count -> message("Orphan metadata records: $count. Originals retained; no automatic recovery.") }
        }
        action("Recover interrupted notebook") {
            work({ notebookStore.pendingIds().map { it to requireNotNull(notebookStore.read(it)).title } }) { pending ->
                if (pending.isEmpty()) message("No paired pending notebook found. Older orphan records are retained.")
                else choose("Choose pending notebook", pending.map { "${it.second} · ${it.first}" }) { index ->
                    confirm("Publish only the verified pending blank PDF with its existing metadata. No existing notebook or ink is replaced.") {
                        work({ notebookStore.recoverPending(pending[index].first) }) { message("Pending notebook recovered"); refresh() }
                    }
                }
            }
        }
        action("Protect existing learning data") {
            confirm("Encrypt the current local learning snapshot with this installation's AndroidKeyStore key. Older plaintext copies and other Study files are not erased or encrypted. Keep a portable protected backup before uninstalling.") {
                work({ store.protectCurrent() }) { changed -> message(if (changed) "Local learning snapshot protected" else "Already protected or no saved learning data") }
            }
        }
        action("Export protected learning backup") {
            confirm("Export learning data in an encrypted, passphrase-protected backup. Books, notebooks, ink and legacy vaults are not included. Choose a trusted local destination; keep your passphrase separately.") { backupPicker(true) }
        }
        action("Restore protected learning backup") {
            confirm("Restore a protected Study V2 learning backup only into an absent or identical snapshot. Different live data will not be overwritten.") { backupPicker(false) }
        }
        action("Import old D05-A learning backup") {
            confirm("Import only an old unencrypted VBK1 learning backup into protected local storage. Originals are not modified. Raw legacy databases and vaults are not supported.") { backupPicker(false, oldFormat = true) }
        }
        action("Redraw workspace") { render() }
        label("Offline only · New learning writes use device-bound encryption. Earlier snapshots stay readable until upgraded. Books, ink, metadata and settings are not encrypted. Optional device-credential shell lock; no legacy vault migration. Reader: InkRead-derived AGPL-3.0-only.",17f)
    }
    internal fun choose(heading: String, options: List<String>, select: (Int)->Unit) {
        if(options.isEmpty()) { message("No available items"); return }
        AlertDialog.Builder(this).setTitle(heading).setItems(options.toTypedArray()) { _,i -> if(!busy && allowed()) select(i) }.setNegativeButton("Cancel",null).show()
    }
    internal fun chooseMany(heading:String, options:List<String>, selected:Set<Int> = emptySet(), done:(Set<Int>)->Unit) {
        val values=selected.toMutableSet()
        AlertDialog.Builder(this).setTitle(heading).setMultiChoiceItems(options.toTypedArray(),BooleanArray(options.size){it in selected}) { _,i,on -> if(on) values.add(i) else values.remove(i) }
            .setNegativeButton("Cancel",null).setPositiveButton("Confirm") { _,_->if(!busy && allowed()) done(values.toSet()) }.show()
    }
    internal fun fields(heading:String, specs:List<Pair<String,String>>, done:(List<String>)->Unit) {
        val c=column().apply{setPadding(dp(16),dp(8),dp(16),dp(8));isFocusableInTouchMode=true}
        val edits=specs.map { (hint,value) -> EditText(this).apply{this.hint=hint;setText(value);textSize=20f;minHeight=dp(60);c.addView(this)} }
        val dialog=AlertDialog.Builder(this).setTitle(heading).setView(ScrollView(this).apply{addView(c)}).setNegativeButton("Cancel",null)
            .setPositiveButton("Save") { _,_->if(!busy && allowed()) done(edits.map{it.text.toString()}) }.create()
        dialog.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN); c.requestFocus();dialog.show()
    }
    internal fun confirm(text:String, done:()->Unit) { AlertDialog.Builder(this).setMessage(text).setNegativeButton("Cancel",null).setPositiveButton("Confirm"){_,_->if(!busy && allowed())done()}.show() }
    private fun savedTarget(file: File): String? = StudyWorkspace.prefs(this, "study_source_positions").getString(file.name,null)
    private fun anchor(file: File, target: String?): ReaderSourceAnchor {
        val edition=ReaderEdition("local",file.name,file.nameWithoutExtension)
        return if(file.extension=="pdf") ReaderSourceAnchor.Pdf(edition,target?.removePrefix("pdf-page:")?.toInt() ?: 0,target!=null)
        else ReaderSourceAnchor.Epub(edition,target ?: "document")
    }
    internal fun selectSource(done:(ReaderSourceAnchor?)->Unit) {
        val choices=books.toList();choose("Source publication",listOf("No source")+choices.map(::title)) { index ->
            if(index==0) done(null) else {
                val file=choices[index-1];val target=savedTarget(file)
                val options=if(target==null)listOf("Resume publication") else listOf("Resume publication","Last saved page location")
                choose("Source location",options){i->
                    runCatching { anchor(file,if(i==1)target else null) }.onSuccess(done).onFailure{message("Source location unavailable")}
                }
            }
        }
    }
    internal fun sourceButton(source:ReaderSourceAnchor?) {
        if (source == null) return
        val label = when (source) {
            is ReaderSourceAnchor.Pdf -> when {
                source.glyphRange?.startsWith(org.vaachak.study.core.PageExcerptLocator.PREFIX) == true -> "Open selected pages"
                source.glyphRange != null -> "Return to selected text"
                source.exact -> "Return to source page"
                else -> "Return to source publication"
            }
            is ReaderSourceAnchor.Epub -> when {
                source.locator.startsWith(org.vaachak.study.core.PageExcerptLocator.PREFIX) -> "Open selected excerpts"
                source.locator.startsWith("range:") -> "Return to selection start"
                source.locator.startsWith("pin:") -> "Return to saved source position"
                else -> "Return to source publication"
            }
        }
        action(label) { openSource(source) }
    }
    internal fun openSource(source:ReaderSourceAnchor) {
        val file=books.firstOrNull{it.name==source.edition.documentId}
        if(file==null) message("Source publication unavailable") else {
            val target=when(source){is ReaderSourceAnchor.Pdf->source.glyphRange ?: if(source.exact)"pdf-page:${source.page}" else null;is ReaderSourceAnchor.Epub->source.locator.takeIf{it.startsWith("pin:") || it.startsWith("range:") || it.startsWith(org.vaachak.study.core.PageExcerptLocator.PREFIX)}}
            if (target?.startsWith(org.vaachak.study.core.PageExcerptLocator.PREFIX) == true) {
                val segments = org.vaachak.study.core.PageExcerptLocator.decode(target, source is ReaderSourceAnchor.Pdf)
                choose("Selected excerpts (original capture pages)", segments.map { "Page ${it.page.toLong() + 1}: ${it.text.replace('\n', ' ').take(80)}" }) { index ->
                    open(file, segments[index].locator)
                }
            } else open(file,target)
        }
    }
    internal fun unavailable(snapshot:LearningSnapshot):Set<java.util.UUID> = snapshot.entries.filter{ row -> sourceOf(row.content)?.let{ s -> books.none{it.name==s.edition.documentId} }==true }.map{it.id}.toSet()
    internal fun <T> work(block:()->T, cleanup:()->Unit = {}, done:(T)->Unit) {
        if(busy || !allowed()) { cleanup(); return }
        val expectedRoot = runCatching { StudyWorkspace.root(this) }.getOrElse { cleanup(); loaded = false; shell("Study unavailable", true); action("Retry") { refresh() }; return }
        if (loaded && loadedRoot != expectedRoot) { cleanup(); refresh(); return }
        busy=true
        worker.execute {
            val result=runCatching { try { require(allowed() && StudyWorkspace.root(this) == expectedRoot); block() } finally { cleanup() } }
            runOnUiThread { busy=false; if(!isFinishing&&!isDestroyed) { if (!allowed()) showLocked() else result.onSuccess(done).onFailure { message("Operation not confirmed. Inspect saved data before retrying."); if(!loaded) { shell("Study unavailable",true);action("Retry") { refresh() }; action("Restore fresh workspace content") { workspacePicker(false) } } } } }
        }
    }
    internal fun refresh() {
        if (busy || !allowed()) return
        loaded = false
        val currentRoot = runCatching { StudyWorkspace.root(this) }.getOrElse { shell("Study unavailable", true); action("Retry") { refresh() }; return }
        if (loadedRoot != null && loadedRoot != currentRoot) readerExcerpt = null
        work({
        var snapshot=store.read()
        if (snapshot.activeExam()!=null) { store.exam { workspace(learning.moment()) }; snapshot=store.read() }
        val rows=Books.list(this).filter{it.extension in setOf("pdf","epub")}
        val metadata = rows.filter{it.name.startsWith("notebook-")}.mapNotNull { f -> notebookStore.read(f.name)?.let { f.name to it } }.toMap()
        val restored = WorkspaceRecovery.restoredTitles(filesDir)
        Triple(Triple(snapshot,rows,Books.recents(this).firstOrNull{r->!File(r.path).name.startsWith("notebook-")}?.let{File(it.path).name}),metadata,restored)
    }) { (state,metadata,restored) -> val (snapshot,rows,last)=state;data=snapshot;files=rows;recent=last;notebookMetadata=metadata;recoveredTitles=restored;loadedRoot=currentRoot;loaded=true;learning.sync();render() }
    }
    private fun openPicker(request:Int) {
        val intent=Intent(Intent.ACTION_OPEN_DOCUMENT).apply {addCategory(Intent.CATEGORY_OPENABLE);type="*/*";putExtra(Intent.EXTRA_MIME_TYPES,if(request==PICK_BOOK) arrayOf("application/pdf","application/epub+zip","application/octet-stream") else arrayOf("application/json","text/plain","application/octet-stream"));addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)}
        try{startActivityForResult(intent,request)}catch(_:android.content.ActivityNotFoundException){message("No file picker available")}
    }
    private fun backupPicker(export: Boolean, oldFormat: Boolean = false) {
        val intent = Intent(if (export) Intent.ACTION_CREATE_DOCUMENT else Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE); type = "application/octet-stream"
            putExtra(Intent.EXTRA_LOCAL_ONLY, true)
            if (export) putExtra(Intent.EXTRA_TITLE, "vaachak-learning.vbp")
            addFlags(if (export) Intent.FLAG_GRANT_WRITE_URI_PERMISSION else Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        try { startActivityForResult(intent, if (export) EXPORT_BACKUP else if (oldFormat) IMPORT_OLD_BACKUP else RESTORE_BACKUP) }
        catch (_: android.content.ActivityNotFoundException) { message("No file picker available") }
    }
    private fun showLocked() {
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        readerExcerpt = null; loaded = false; loadedRoot = null; data = LearningSnapshot(emptyList()); files = emptyList(); notebookMetadata = emptyMap(); recoveredTitles = emptyMap()
        learning.resetFocus(); shell("Study locked", true)
        action("Unlock with device credential") { requestCredential() }
    }
    @Suppress("DEPRECATION")
    private fun requestCredential(disable: Boolean = false) {
        if (busy || credentialRequest || (disable && (!allowed() || !lockEnabled))) return
        val manager = getSystemService(android.app.KeyguardManager::class.java)
        if (manager == null || !manager.isDeviceSecure) { message("A secure device screen lock is required. No access bypass is provided."); return }
        val intent = manager.createConfirmDeviceCredentialIntent("Unlock Study", "Confirm the device credential")
        if (intent == null) { message("Device credential confirmation unavailable"); return }
        credentialRequest = true; credentialDisable = disable
        try { startActivityForResult(intent, CONFIRM_CREDENTIAL) }
        catch (_: android.content.ActivityNotFoundException) { credentialRequest = false; message("Device credential confirmation unavailable") }
    }
    private fun workspacePicker(export: Boolean) {
        val intent = Intent(if (export) Intent.ACTION_CREATE_DOCUMENT else Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE); type = "application/octet-stream"; putExtra(Intent.EXTRA_LOCAL_ONLY, true)
            if (export) putExtra(Intent.EXTRA_TITLE, "vaachak-workspace.vwa")
            addFlags(if (export) Intent.FLAG_GRANT_WRITE_URI_PERMISSION else Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        try { startActivityForResult(intent, if (export) EXPORT_WORKSPACE else RESTORE_WORKSPACE) }
        catch (_: android.content.ActivityNotFoundException) { message("No file picker available") }
    }
    private fun backupPassphrase(export: Boolean, uri: android.net.Uri, workspace: Boolean = false) {
        val content = column().apply { setPadding(dp(16), dp(8), dp(16), dp(8)) }
        fun password(hintText: String) = EditText(this).apply {
            hint = hintText; textSize = 20f; minHeight = dp(60); isSaveEnabled = false
            inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
            filters = arrayOf(android.text.InputFilter.LengthFilter(128)); content.addView(this)
        }
        val first = password("Passphrase (12–128 characters)")
        val again = if (export) password("Confirm passphrase") else null
        val dialog = AlertDialog.Builder(this).setTitle(if (export) "Protect backup" else "Unlock backup")
            .setView(content).setNegativeButton("Cancel", null)
            .setPositiveButton(if (export) "Export" else "Restore") { _, _ ->
                val pass = CharArray(first.text.length) { first.text[it] }
                val confirmation = again?.let { field -> CharArray(field.text.length) { field.text[it] } }
                val valid = pass.size in 12..128 && (confirmation == null || pass.contentEquals(confirmation))
                confirmation?.fill('\u0000')
                if (!valid || busy || !allowed()) { pass.fill('\u0000'); message("Passphrase invalid or workspace busy. Retry the operation.") }
                else work({
                    if (workspace) WorkspaceAccess.recovery {
                            val recovery = WorkspaceRecovery(filesDir, AndroidLearningKey)
                            if (export) requireNotNull(contentResolver.openOutputStream(uri, "w")).use { out ->
                                val names = recoveredTitles + titles.all.mapNotNull { (id, value) -> (value as? String)?.let { id to it } }.toMap()
                                recovery.export(out, pass, names)
                            } else requireNotNull(contentResolver.openInputStream(uri)).use { recovery.restore(it, pass) }
                            true
                        } else if (export) { requireNotNull(contentResolver.openOutputStream(uri, "w")).use { store.exportProtected(it, pass) }; true }
                        else requireNotNull(contentResolver.openInputStream(uri)).use { store.restoreProtected(it, pass) }
                }, cleanup = { pass.fill('\u0000') }) { result ->
                    message(if (workspace) { if (export) "Workspace content exported" else "Fresh workspace restored" } else if (export) "Protected learning backup exported" else if (result) "Protected learning backup restored" else "Identical learning snapshot already present")
                    if (!export) refresh()
                }
            }.create()
        dialog.setOnDismissListener { first.text.clear(); again?.text?.clear() }
        dialog.window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        dialog.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN)
        dialog.show()
        dialog.window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
    }
    internal var importDeck:java.util.UUID?=null
    internal fun importCards(deck:java.util.UUID){importDeck=deck;openPicker(PICK_CARDS)}
    internal fun importQuestions(){openPicker(PICK_QUESTIONS)}
    @Deprecated("Activity result callback retained for API 27 platform-only shell")
    override fun onActivityResult(requestCode:Int,resultCode:Int,data:Intent?) {
        super.onActivityResult(requestCode,resultCode,data)
        if (requestCode == READER_RESULT) {
            if (allowed() && resultCode == RESULT_OK && data != null) {
                val excerpt = runCatching { StudyExcerpt.create(
                    requireNotNull(data.getStringExtra(StudyExcerpt.TEXT)),
                    requireNotNull(data.getStringExtra(StudyExcerpt.EDITION)),
                    requireNotNull(data.getStringExtra(StudyExcerpt.LOCATION))) }.getOrNull()
                if (excerpt != null && books.any { it.name == excerpt.source.edition.documentId }) {
                    readerExcerpt = excerpt; learning.resetFocus(); page = "Flashcards"; offset = 0
                    refresh()
                } else message("Reader excerpt unavailable")
            }
            return
        }
        if (requestCode == CONFIRM_CREDENTIAL) {
            val requested = credentialRequest; val disable = credentialDisable; credentialRequest = false; credentialDisable = false
            if (requested && resultCode == RESULT_OK && getSystemService(android.app.KeyguardManager::class.java)?.isDeviceSecure == true) {
                if (settings.edit().putBoolean("credential_lock", !disable).commit()) {
                    unlocked = !disable
                    if (disable) window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE) else window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
                    refresh()
                }
                else message("Credential-lock setting not confirmed")
            }
            return
        }
        if (!allowed() || resultCode!=RESULT_OK)return;val uri=data?.data?:return
        when(requestCode){
            EXPORT_WORKSPACE -> backupPassphrase(true, uri, workspace = true)
            RESTORE_WORKSPACE -> backupPassphrase(false, uri, workspace = true)
            EXPORT_BACKUP -> backupPassphrase(true, uri)
            RESTORE_BACKUP -> backupPassphrase(false, uri)
            IMPORT_OLD_BACKUP -> work({ requireNotNull(contentResolver.openInputStream(uri)).use { store.restoreSnapshot(it) } }) { restored -> message(if (restored) "Old backup imported into protected storage" else "Identical learning snapshot already present"); refresh() }
            PICK_BOOK -> work({ val file=Books.importFrom(this,uri)?:error("Import failed");file }) { file->open(file) }
            PICK_CARDS -> { val deck=importDeck?:return;work({ val cards=requireNotNull(contentResolver.openInputStream(uri)).use(LearningImport::cards);store.learning{cards.forEach{card(deck,it,now)}} }) { refresh() } }
            PICK_QUESTIONS -> work({val questions=requireNotNull(contentResolver.openInputStream(uri)).use(LearningImport::questions);store.learning{questions.forEach{question(it)}}}) {refresh()}
        }
    }
    private fun nameNotebook(source:File?) {
        fields(if(source==null) "New notebook" else "Linked notebook",listOf("Notebook title" to "","Pages (1–100)" to "20")) { values ->
            val name=values[0].trim().take(100);val count=values[1].toIntOrNull()
            if(name.isBlank()||count==null||count !in 1..100){message("Enter a title and 1–100 pages");return@fields}
            val target=source?.let(::savedTarget)
            val create:(String?)->Unit={selected->work({notebookStore.create(StudyNotebookStore.Record(name,source?.name,selected),count)}) {open(it)}}
            if(target!=null)choose("Link location",listOf("Resume publication","Last saved page location")){i->create(if(i==1)target else null)} else create(null)
        }
    }
    private fun open(file:File, target:String?=null) {
        if (!allowed()) return
        if(!file.isFile||file.canonicalFile.parentFile!=Books.dir(this).canonicalFile){message("Document unavailable");return}
        val launch=Intent(this,ReaderActivity::class.java).putExtra(ReaderActivity.EXTRA_BOOK_PATH,file.absolutePath).putExtra(ReaderActivity.EXTRA_BOOK_ID,file.name)
        if(target!=null)launch.putExtra(ReaderActivity.EXTRA_STUDY_EDITION,file.name).putExtra(ReaderActivity.EXTRA_STUDY_SOURCE,target)
        startActivityForResult(launch, READER_RESULT)
    }
    private companion object {const val PICK_BOOK=120;const val PICK_CARDS=121;const val PICK_QUESTIONS=122;const val EXPORT_BACKUP=123;const val RESTORE_BACKUP=124;const val IMPORT_OLD_BACKUP=125;const val EXPORT_WORKSPACE=126;const val RESTORE_WORKSPACE=127;const val CONFIRM_CREDENTIAL=128;const val READER_RESULT=129;val worker=Executors.newSingleThreadExecutor()}
}
