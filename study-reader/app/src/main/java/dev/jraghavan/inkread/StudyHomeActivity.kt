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
import android.view.View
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
    private var annotationFilter = StudyR412Presentation.AnnotationFilter.ALL
    private var sortRecent = false
    private var settingsPage = "Appearance"
    @Volatile private var renderGeneration = 0L
    private var selectedDocument: String? = null
    private var collection: String? = null
    private val collections get() = StudyWorkspace.prefs(this, "study_collections_v1")
    private val authors get() = StudyWorkspace.prefs(this, "study_author_overrides_v1")
    private fun author(file:File):String? = authors.getString(file.name,null) ?: Books.metaAuthor(this,file.name)
    private fun collectionNames():List<Pair<String,String>> = collections.all.mapNotNull { (key,value) ->
        if(key.startsWith("name.") && value is String) key.removePrefix("name.") to value else null
    }.sortedWith(compareBy<Pair<String,String>> { it.second.lowercase(java.util.Locale.ROOT) }.thenBy { it.first })
    private fun members(id:String):Set<String> = collections.getStringSet("members.$id",emptySet())?.toSet().orEmpty()
    private val preset get() = StudyR4Presentation.textPreset(settings.getString("text_preset",null),settings.getBoolean("extra_large",false))
    private val textScale get() = preset.multiplier
    private val grid get() = settings.getBoolean("library_grid",true)
    internal var readerExcerpt: StudyExcerpt? = null
        private set
    internal var excerptDestination = StudyR410Routes.Destination.FLASHCARD
        private set
    internal fun discardReaderExcerpt() { readerExcerpt = null; excerptDestination = StudyR410Routes.Destination.FLASHCARD }
    private var offset = 0
    internal lateinit var body: LinearLayout
        private set
    internal val extra get() = preset == StudyR4Presentation.TextPreset.EXTRA_LARGE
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
    override fun onPause() { foreground = false; renderGeneration++; learning.pause(); super.onPause() }
    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (loaded && !busy && allowed()) render()
    }
    @Deprecated("Platform back callback retained for Android API 27")
    override fun onBackPressed() {
        if (busy) return
        if (!allowed()) { super.onBackPressed(); return }
        if (learning.back()) return
        if (page != "Home") navigate(StudyR4Presentation.parent(page)) else super.onBackPressed()
    }
    internal fun dp(n: Int) = (n * resources.displayMetrics.density).toInt()
    internal fun title(file: File): String = StudyR46Layout.visibleTitle(notebookMetadata[file.name]?.title ?: titles.getString(file.name, null)
        ?: recoveredTitles[file.name] ?: Books.metaTitle(this, file.name), file.name)
    internal fun message(value: String) { Toast.makeText(this, value, Toast.LENGTH_LONG).show() }
    internal fun label(value: String, size: Float = 20f, strong: Boolean = false): TextView = TextView(this).apply {
        text = value; textSize = size * textScale
        setTextColor(Color.BLACK); setLineSpacing(dp(4).toFloat(), 1f)
        if (strong) {
            setTypeface(null, Typeface.BOLD)
            if (android.os.Build.VERSION.SDK_INT >= 28) isAccessibilityHeading = true
        }
        val topDp = StudyR4Presentation.topInset(page, grid, resources.configuration.screenWidthDp, textScale); setPadding(0, dp(topDp), 0, dp(StudyR4Presentation.bottomInset(topDp))); body.addView(this)
    }
    private fun button(value: String, active: Boolean = false, primary: Boolean = false, onClick: () -> Unit): Button = Button(this).apply {
        text = value; textSize = 20f * textScale; isAllCaps = false
        minHeight = StudyR4Presentation.minimumTargetPx(60, resources.displayMetrics.density); minWidth = StudyR4Presentation.minimumTargetPx(56, resources.displayMetrics.density); isSelected = active; setTextColor(if (active || primary) Color.WHITE else Color.BLACK)
        background = GradientDrawable().apply {
            setColor(if (active || primary) Color.BLACK else Color.WHITE); setStroke(dp(1).coerceAtLeast(1), Color.BLACK)
            cornerRadius = dp(8).toFloat()
        }
        setPadding(dp(12), dp(8), dp(12), dp(8)); setOnClickListener { if (!busy && (allowed() || value == "Unlock with device credential")) onClick() }
    }
    internal fun action(value: String, active: Boolean = false, primary: Boolean = false, onClick: () -> Unit) {
        body.addView(button(value, active, primary, onClick), LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(9) })
    }
    private fun column() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(Color.WHITE) }
    private fun rule():View = View(this).apply { setBackgroundColor(Color.BLACK); layoutParams=LinearLayout.LayoutParams(-1,dp(1).coerceAtLeast(1)) }
    internal fun panel(heading:String, headingSize:Float=24f, content:()->Unit) {
        val previous=body
        val section=column().apply {
            background=GradientDrawable().apply { setColor(Color.WHITE);setStroke(dp(1).coerceAtLeast(1),Color.BLACK);cornerRadius=dp(10).toFloat() }
            setPadding(dp(16),dp(8),dp(16),dp(8))
        }
        previous.addView(section,LinearLayout.LayoutParams(-1,-2).apply { bottomMargin=dp(16) })
        body=section
        try { label(heading,headingSize,true);content() } finally { body=previous }
    }
    private var focusedShell = false
    private var paneWidthDp: Int? = null
    private fun availableDp() = paneWidthDp ?: StudyR46Layout.contentDp(resources.configuration.screenWidthDp,textScale,focusedShell)
    /** The same children are created in reading order in both layouts. */
    internal fun paired(left:()->Unit,right:()->Unit) {
        val old=body
        val priorWidth=paneWidthDp
        if(!StudyR46Layout.paired(availableDp(),textScale)) { left();right();return }
        val row=LinearLayout(this).apply { orientation=LinearLayout.HORIZONTAL; tag="study-r46-paired" }
        old.addView(row,LinearLayout.LayoutParams(-1,-2))
        val half=(availableDp()-16)/2
        try {
            for((index,content) in listOf(left,right).withIndex()) {
                val cell=column()
                row.addView(cell,LinearLayout.LayoutParams(0,-2,1f).apply { if(index==0)marginEnd=dp(16) })
                body=cell;paneWidthDp=half;content()
            }
        } finally { body=old;paneWidthDp=priorWidth }
    }
    internal fun actionRow(options:List<Pair<String,()->Unit>>) {
        if(!StudyR46Layout.paired(availableDp(),textScale) || options.size != 2) {
            options.forEach { (name,act)->action(name,onClick=act) };return
        }
        val row=LinearLayout(this).apply { orientation=LinearLayout.HORIZONTAL }
        options.forEachIndexed { index,(name,act) -> row.addView(button(name,onClick=act),LinearLayout.LayoutParams(0,-2,1f).apply { if(index==0)marginEnd=dp(8);bottomMargin=dp(9) }) }
        body.addView(row)
    }
    internal fun shell(heading: String, focus: Boolean = false) {
        renderGeneration++
        focusedShell=focus;paneWidthDp=null
        val outer=column()
        val root = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setBackgroundColor(Color.WHITE) }
        val wide = resources.configuration.screenWidthDp >= 600
        val main = column()
        if (!focus) {
            val nav = LinearLayout(this).apply { orientation = if (wide) LinearLayout.VERTICAL else LinearLayout.HORIZONTAL; setPadding(dp(12),dp(16),dp(8),dp(16)) }
            val active=StudyR4Presentation.destination(page)
            StudyR4Presentation.DESTINATIONS.forEach { entry ->
                if(wide && entry==StudyR4Presentation.Destination.SETTINGS) nav.addView(View(this),LinearLayout.LayoutParams(1,dp(24)))
                val icon=when(entry){
                    StudyR4Presentation.Destination.TODAY->R.drawable.ic_menu_home
                    StudyR4Presentation.Destination.LIBRARY->R.drawable.ic_menu_library
                    StudyR4Presentation.Destination.NOTES->R.drawable.ic_menu_marks
                    StudyR4Presentation.Destination.TUTOR->R.drawable.ic_menu_contents
                    StudyR4Presentation.Destination.PRACTICE->R.drawable.ic_menu_bookmark
                    StudyR4Presentation.Destination.SETTINGS->R.drawable.ic_settings
                }
                val item=button(entry.label,active==entry){navigate(entry.route)}.apply {
                    setCompoundDrawablesRelativeWithIntrinsicBounds(if(wide) icon else 0,0,0,0)
                    compoundDrawableTintList=android.content.res.ColorStateList.valueOf(if(active==entry) Color.WHITE else Color.BLACK)
                    compoundDrawablePadding=dp(6)
                    gravity=android.view.Gravity.CENTER_VERTICAL or (if(wide) android.view.Gravity.START else android.view.Gravity.CENTER_HORIZONTAL)
                    background=GradientDrawable().apply {
                        setColor(if(active==entry)Color.BLACK else Color.WHITE)
                        cornerRadius=dp(8).toFloat()
                    }
                }
                nav.addView(item, LinearLayout.LayoutParams(if (wide) -1 else -2, -2).apply { bottomMargin = dp(8); marginEnd = dp(6) })
            }
            if (wide) {
                root.addView(ScrollView(this).apply { addView(nav) }, LinearLayout.LayoutParams(dp((174*textScale).toInt()), -1))
                root.addView(View(this).apply { setBackgroundColor(Color.BLACK) },LinearLayout.LayoutParams(dp(1).coerceAtLeast(1),-1))
            } else main.addView(HorizontalScrollView(this).apply { addView(nav) }, LinearLayout.LayoutParams(-1, -2))
            val brand=column().apply { setPadding(dp(24),dp(16),dp(24),dp(12)) }
            brand.addView(TextView(this).apply { text="Vaachak Study";textSize=32f*textScale;setTypeface(null,Typeface.BOLD);setTextColor(Color.BLACK) })
            brand.addView(TextView(this).apply { text="Local workspace";textSize=17f*textScale;setTextColor(Color.BLACK) })
            outer.addView(brand);outer.addView(rule())
        }
        val header = TextView(this).apply { text = heading; textSize = (if(focus) 32f else 28f)*textScale; setTextColor(Color.BLACK); setTypeface(null,Typeface.BOLD); setPadding(dp(24),dp(18),dp(24),dp(12)); if (android.os.Build.VERSION.SDK_INT >= 28) isAccessibilityHeading = true }
        main.addView(header); main.addView(rule())
        body = column().apply { setPadding(dp(24),dp(16),dp(24),dp(24)); isFocusableInTouchMode = true }
        main.addView(ScrollView(this).apply { addView(body, ViewGroup.LayoutParams(-1,-2)) }, LinearLayout.LayoutParams(-1,0,1f))
        root.addView(main, LinearLayout.LayoutParams(0,-1,1f))
        outer.addView(root,LinearLayout.LayoutParams(-1,0,1f));setContentView(outer);body.requestFocus()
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
        shell(StudyR4Presentation.heading(page))
        when (page) {
            "Home" -> home()
            "Library" -> library(false)
            "Notebooks" -> library(true)
            "Text notes and highlights" -> readingRegister()
            "Document details" -> documentDetails(false)
            "Notebook details" -> documentDetails(true)
            "Collections" -> collectionScreen()
            "Settings" -> preferences()
            else -> learning.render(page)
        }
    }
    internal fun redraw() = render()
    private fun home() {
        paired({
            panel("Continue reading") {
                val last = books.firstOrNull { it.name == recent }
                if (last != null) {
                    label(title(last),24f,true); author(last)?.let { label(it,17f) }
                    progress(last);action("Resume reading",primary=true) { open(last) }
                } else { label("No publication opened yet.");action("Import PDF / EPUB") { openPicker(PICK_BOOK) } }
            }
            panel("Today's study") {
                val goal=TutorPlannerEngine(data,now,unavailable(data)).preferences(null)
                if(goal!=null) { label(goal.goal);label("${StudyR4Presentation.quantity(goal.minutes, "minute")} per day",17f) }
                else action("Set a learning goal") { learning.preferences() }
                action(StudyR4Presentation.quantity(data.due(now).size, "due card")) { navigate("Flashcards") }
                val plan=tutorPlans(data).firstOrNull()?.let { TutorPlannerEngine(data,now,unavailable(data)).view(it) }
                if(plan!=null) {
                    label("${plan.tasks.count { it.status==TutorTaskStatus.COMPLETED }}/${plan.tasks.size} tasks completed · ${plan.date.date}",17f)
                    learning.todayTasks(plan)
                }
                if(goal!=null) action("Edit study goal") { learning.preferences() }
                action("Daily learning plan") { navigate("Planner") }
            }
        },{
            panel("Recent notebooks") {
                if(notes.isEmpty()) label("No notebooks yet.")
                notes.sortedByDescending { Books.lastOpened(this,it.name) }.take(3).forEach { file -> action(title(file)) { open(file) } }
                actionRow(listOf("New notebook" to { nameNotebook(null) }, "All notes" to { navigate("Notebooks") }))
            }
            panel("Study overview") {
                label("Notes and highlights: ${data.readingAnnotations.size} · ${StudyR4Presentation.quantity(data.questions.size, "authored question")}",17f)
                actionRow(listOf("Text notes and highlights" to { navigate("Text notes and highlights") }, "Manage collections" to { navigate("Collections") }))
            }
            panel("Library") {
                label("${StudyR4Presentation.quantity(books.size, "publication")} · ${StudyR4Presentation.quantity(collectionNames().size, "collection")}",17f)
                actionRow(listOf("Browse library" to { navigate("Library") }, "Import PDF / EPUB" to { openPicker(PICK_BOOK) }))
                collectionNames().take(3).forEach { (id, name) ->
                    action("Collection: $name") { collection = id; libraryQuery = ""; navigate("Library") }
                }
            }
        })
    }
    private fun progress(file:File) {
        val percent=Books.progress(this,file.name).coerceIn(0,100)
        val pages=Books.metaPages(this,file.name)
        label(if(pages>0) "Page ${(Books.metaPage(this,file.name)+1).coerceIn(1,pages)} of $pages · $percent%" else "Position not recorded",17f)
        if(pages>0) body.addView(ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal).apply {
            max=100;this.progress=percent;progressTintList=android.content.res.ColorStateList.valueOf(Color.BLACK)
            contentDescription="Reading progress $percent percent"
        },LinearLayout.LayoutParams(-1,dp(12)))
    }
    private fun library(notebooks: Boolean) {
        if (notebooks && excerptDestination == StudyR410Routes.Destination.NOTEBOOK) readerExcerpt?.let { excerpt ->
            panel("Note from reader selection") {
                label(excerpt.text,17f)
                sourceButton(excerpt.source)
                action("Create typed note from selection") { editReadingAnnotation(excerpt = excerpt) }
                action("Create linked notebook from selection") { createExcerptNotebook(excerpt) }
                action("Discard reader excerpt") { discardReaderExcerpt(); redraw() }
            }
        }
        actionRow(listOf((if(notebooks) "New notebook" else "Import PDF / EPUB") to {
            if(notebooks) nameNotebook(null) else openPicker(PICK_BOOK)
        },(if(query.isBlank()) "Search" else "Search: $query") to {
            fields("Search", listOf((if(notebooks) "Title" else "Title or author") to query)) { query = it[0]; offset=0; render() }
        }))
        if (notebooks) action("Text notes and highlights") { navigate("Text notes and highlights") }
        if (query.isNotBlank()) action("Clear search") { query=""; offset=0; render() }
        if (!notebooks) {
            val names=collectionNames()
            val chosen=names.firstOrNull { it.first==collection }
            actionRow(listOf("Collection: ${chosen?.second?:"All publications"}" to {
                choose("Collection", listOf("All publications")+names.map { it.second }) { collection=names.getOrNull(it-1)?.first;offset=0;render() }
            },"Manage collections" to { navigate("Collections") }))
            actionRow(listOf("Format: $filter" to {
                choose("Publication format",listOf("All","PDF","EPUB")) { filter=listOf("All","PDF","EPUB")[it]; offset=0; render() }
            },(if(grid) "View: Grid" else "View: List") to { settings.edit().putBoolean("library_grid",!grid).apply();render() }))
        }
        action(if (sortRecent) "Sort: Recently opened" else "Sort: Title") { sortRecent = !sortRecent; offset = 0; render() }
        val available=if(notebooks) notes else books
        val byId=available.associateBy { it.name }
        val documents=available.map { StudyR4Presentation.Document(it.name,title(it),if(notebooks) null else author(it),it.extension,Books.lastOpened(this,it.name)) }
        val rows=StudyR4Presentation.catalog(documents,query,if(notebooks) "All" else filter,sortRecent,
            if(notebooks) null else collection?.let(::members)).mapNotNull { byId[it.id] }
        offset = StudyLibraryWindow.offset(offset, rows.size)
        label(StudyR4Presentation.quantity(rows.size, if(notebooks) "notebook" else "publication"),17f)
        if (rows.isEmpty()) label(if(notebooks && query.isBlank()) "No notebooks yet. Create a notebook."
            else if(notebooks) "No matching notebooks. Change the search."
            else "No matching items. Import or change the search and filters.")
        else label("Showing ${offset + 1}–${minOf(offset + StudyLibraryWindow.SIZE, rows.size)} of ${rows.size}",17f)
        val columns=if(!notebooks && grid) StudyR46Layout.coverColumns(availableDp(),textScale) else 1
        rows.drop(offset).take(StudyLibraryWindow.SIZE).chunked(columns).forEach { group ->
            if(columns==1) catalogCard(group.single(),notebooks,!notebooks && grid)
            else {
                val old=body;val row=LinearLayout(this).apply { orientation=LinearLayout.HORIZONTAL };old.addView(row)
                try {
                    group.forEach { file ->
                        val cell=column();row.addView(cell,LinearLayout.LayoutParams(0,-2,1f).apply { marginEnd=dp(8) })
                        body=cell;catalogCard(file,notebooks,true)
                    }
                    repeat(columns-group.size) { row.addView(View(this),LinearLayout.LayoutParams(0,1,1f).apply { marginEnd=dp(8) }) }
                } finally { body=old }
            }
        }
        if(offset>0) action("Previous 12") { offset=(offset-12).coerceAtLeast(0); render() }
        if(offset+12<rows.size) action("Next 12") { offset+=12; render() }
    }
    private fun readingRegister() {
        action("Back to notebooks") { navigate("Notebooks") }
        action("New text note", primary = true) { editReadingAnnotation() }
        action("Export protected learning backup") {
            confirm("Export encrypted learning data, including text notes and highlighted passages. Publications and handwriting are not included.") { backupPicker(true) }
        }
        action(if (query.isBlank()) "Search text notes and highlights" else "Search: $query") {
            fields("Search notes", listOf("Title or text" to query)) { query = it[0]; offset = 0; render() }
        }
        if (query.isNotBlank()) action("Clear search") { query = ""; offset = 0; render() }
        action("Type: ${annotationFilter.label}") {
            val filters = StudyR412Presentation.AnnotationFilter.values()
            choose("Note type", filters.map { it.label }) { index -> annotationFilter = filters[index]; offset = 0; render() }
        }
        label("Passage records are separate from native ink; removing a record does not erase handwriting.",17f)
        val rows = data.readingAnnotations.filter {
            val note = it.content as ReadingAnnotation
            annotationFilter.accepts(note.kind == ReadingAnnotation.Kind.NOTE) &&
                listOf(note.title, note.body, note.excerpt).any { value -> value.contains(query, ignoreCase = true) }
        }.sortedWith(compareBy<LearningEntry> { (it.content as ReadingAnnotation).title.lowercase(java.util.Locale.ROOT) }.thenBy { it.id })
        label(StudyR4Presentation.quantity(rows.size, "result"),17f)
        if (rows.isEmpty()) label("No matching text notes or highlighted passages.")
        offset = StudyLibraryWindow.offset(offset, rows.size)
        rows.drop(offset).take(StudyLibraryWindow.SIZE).forEach { row ->
            val note = row.content as ReadingAnnotation
            panel(note.title) {
                val isNote = note.kind == ReadingAnnotation.Kind.NOTE
                label(if (isNote) "Text note" else "Highlighted passage",17f)
                if (note.excerpt.isNotEmpty()) label(note.excerpt,17f)
                if (isNote) label(note.body)
                sourceButton(note.source)
                if (isNote) action("Edit text note") { editReadingAnnotation(previous = row) }
                action(if (isNote) "Delete text note" else "Remove passage from register") {
                    confirm("Remove this text record only? Publication and native handwriting are retained.") {
                        work({ store.learning { delete(row.id, row.revision) } }) { refresh() }
                    }
                }
            }
        }
        if(offset>0) action("Previous 12") { offset=(offset-12).coerceAtLeast(0); render() }
        if(offset+12<rows.size) action("Next 12") { offset+=12; render() }
    }
    private fun editReadingAnnotation(previous: LearningEntry? = null, excerpt: StudyExcerpt? = null) {
        val old = previous?.content as? ReadingAnnotation
        fields(if (old == null) "New text note" else "Edit text note",
            listOf("Title" to old?.title.orEmpty(), "Note" to old?.body.orEmpty())) { values ->
            val value = runCatching {
                ReadingAnnotation(ReadingAnnotation.Kind.NOTE, values[0], values[1],
                    old?.excerpt ?: excerpt?.text.orEmpty(), old?.source ?: excerpt?.source)
            }.getOrElse { message("Enter a valid title and note (up to 4096 UTF-8 bytes)."); return@fields }
            work({
                if (excerpt != null) {
                    require(readerExcerpt == excerpt && excerptDestination == StudyR410Routes.Destination.NOTEBOOK)
                    StudyFiles.verifyEdition(books.single { it.name == excerpt.source.edition.documentId })
                }
                store.learning { readingAnnotation(value, previous) }
            }) {
                if (excerpt != null) discardReaderExcerpt()
                page = "Text notes and highlights"; query = ""; offset = 0
                annotationFilter = StudyR412Presentation.AnnotationFilter.ALL
                refresh()
            }
        }
    }
    /** Keep a single cover child. A recycled row cannot attach a stale bitmap. */
    internal fun showCachedCover(slot: FrameLayout, placeholder: TextView, bitmap: android.graphics.Bitmap) {
        if (placeholder.parent !== slot || slot.childCount != 1) {
            bitmap.recycle()
            return
        }
        val image = ImageView(this).apply {
            adjustViewBounds = true
            scaleType = ImageView.ScaleType.FIT_CENTER
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            setImageBitmap(bitmap)
        }
        slot.removeView(placeholder)
        slot.addView(image, FrameLayout.LayoutParams(-1, -1))
    }

    private fun catalogCard(file:File,notebook:Boolean,cover:Boolean) {
        panel(title(file)) {
            if(cover) {
                val coverSlot=FrameLayout(this).apply {
                    tag="study-r46-cover"
                    background=GradientDrawable().apply { setColor(Color.WHITE);setStroke(dp(1).coerceAtLeast(1),Color.BLACK);cornerRadius=dp(6).toFloat() }
                }
                val placeholder=TextView(this).apply {
                    text=file.extension.uppercase(java.util.Locale.ROOT);textSize=24f*textScale;setTypeface(null,Typeface.BOLD)
                    setTextColor(Color.BLACK);gravity=android.view.Gravity.CENTER
                    contentDescription="No cached cover · ${file.extension.uppercase(java.util.Locale.ROOT)}"
                }
                coverSlot.addView(placeholder,FrameLayout.LayoutParams(-1,-1))
                body.addView(coverSlot,LinearLayout.LayoutParams(-1,dp(128)))
                val root=loadedRoot;val generation=renderGeneration
                worker.execute {
                    if(generation!=renderGeneration || !allowed()) return@execute
                    val bitmap=runCatching {
                        if(root==null || StudyWorkspace.root(this)==root) {
                            val thumbnail=Books.thumbFile(this,file.name)
                            if(thumbnail.isFile && thumbnail.length() in 1..1_048_576) {
                                val bounds=android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds=true }
                                android.graphics.BitmapFactory.decodeFile(thumbnail.absolutePath,bounds)
                                if(bounds.outWidth in 1..2048 && bounds.outHeight in 1..2048) Books.loadThumbnail(this,file.name) else null
                            } else null
                        } else null
                    }.getOrNull()
                    if(bitmap!=null) runOnUiThread {
                        if(!isDestroyed && allowed() && loadedRoot==root && generation==renderGeneration && placeholder.isAttachedToWindow) {
                            showCachedCover(coverSlot, placeholder, bitmap)
                        } else bitmap.recycle()
                    }
                }
            }
            if(!notebook) { label("${file.extension.uppercase(java.util.Locale.ROOT)} · ${author(file)?:"Author unavailable"}",17f);progress(file) }
            action(if(notebook) "Open notebook" else "Read") { open(file) }
            action("Details") { selectedDocument=file.name;navigate(if(notebook) "Notebook details" else "Document details") }
        }
    }
    private fun documentDetails(notebook:Boolean) {
        action(if(notebook) "Back to Notes" else "Back to Library") { navigate(if(notebook) "Notebooks" else "Library") }
        val file=(if(notebook) notes else books).firstOrNull { it.name==selectedDocument }
        if(file==null) { label("Publication unavailable. Original metadata and source links are retained.");return }
        label(title(file),28f,true)
        if(!notebook) { label(author(file)?:"Author unavailable",20f);progress(file) }
        action(if(notebook) "Open notebook" else "Read",primary=true) { open(file) }
        action(if(notebook) "Rename" else "Edit title and author") {
            val specs=if(notebook) listOf("Title" to title(file)) else listOf("Title" to title(file),"Author" to author(file).orEmpty())
            fields("Edit details",specs) { values ->
                val value=values[0].trim().take(100);if(value.isBlank()) message("Enter a title") else work({
                    if(notebook) {
                        val prior=notebookMetadata[file.name]
                        notebookStore.write(file.name,StudyNotebookStore.Record(value,prior?.sourceId ?: links.getString(file.name,null),prior?.target))
                    } else {
                        check(titles.edit().putString(file.name,value).commit())
                        val a=values[1].trim().take(160);check(authors.edit().apply { if(a.isBlank()) remove(file.name) else putString(file.name,a) }.commit())
                    }
                }) { refresh() }
            }
        }
        action("Edition details") {
            AlertDialog.Builder(this,R.style.StudyDialog).setTitle("Edition details")
                .setMessage("Local edition identifier:\n${file.name}").setPositiveButton("Close",null).create().showStudy(textScale)
        }
        if(!notebook) {
            panel("File information") {
                label("Format: ${file.extension.uppercase(java.util.Locale.ROOT)}",17f)
                label("Size: ${file.length()} bytes",17f)
                label("Storage: App-private publication copy",17f)
            }
            action("New linked notebook") { nameNotebook(file) }
            action("Collection membership") {
                val choices=collectionNames()
                if(choices.isEmpty()) { message("Create a collection first");return@action }
                chooseMany("Collections",choices.map { it.second },choices.indices.filter { file.name in members(choices[it].first) }.toSet()) { selected ->
                    work({
                        val edit=collections.edit()
                        choices.forEachIndexed { i,c -> edit.putStringSet("members.${c.first}",if(i in selected) members(c.first)+file.name else members(c.first)-file.name) }
                        check(edit.commit())
                    }) { refresh() }
                }
            }
            panel("Linked notebooks") {
                val linked=notes.filter { (notebookMetadata[it.name]?.sourceId ?: links.getString(it.name,null))==file.name }
                if(linked.isEmpty()) label("No linked notebooks.")
                linked.forEach { n -> action(title(n)) { open(n) } }
            }
            panel("Linked flashcards") {
                val linked=data.cards.filter { (it.content as LearningCard).draft.source?.edition?.documentId==file.name }
                label(StudyR4Presentation.quantity(linked.size, "linked card"),17f)
                if(linked.isNotEmpty()) action("Open flashcards") { navigate("Flashcards") }
            }
            if(file.extension=="epub") action("Inspect saved layout ink") {
                work({ StudyInkInventory.inspect(file) }) { partitions ->
                    val summary = if (partitions.isEmpty()) "No saved page files found." else partitions.joinToString("\n") { "${it.layout}: ${it.pageFiles} page files" }
                    AlertDialog.Builder(this, R.style.StudyDialog).setTitle("Preserved ink partitions")
                        .setMessage(summary + "\n\nPage files are not a verified mapping to the current layout. Nothing was moved, decoded or deleted.")
                        .setPositiveButton("Close", null).create().showStudy(textScale)
                }
            }
        } else (notebookMetadata[file.name]?.sourceId ?: links.getString(file.name,null))?.let { id ->
            val source=books.firstOrNull { it.name==id }
            if(source==null) {
                label("Linked publication unavailable",17f)
                offerExactRestore(id)
            } else action("Return to ${title(source)}") { open(source,notebookMetadata[file.name]?.target) }
        }
    }
    private fun collectionScreen() {
        action("Back to Library") { navigate("Library") }
        val names=collectionNames()
        action("Create collection") { fields("New collection",listOf("Name" to "")) { values ->
            val name=runCatching { StudyR4Presentation.collectionName(values[0]) }.getOrNull()
            if(name==null || names.any { it.second.equals(name,true) } || names.size>=100) message("Enter a distinct collection name (limit 100).")
            else work({check(collections.edit().putString("name.${java.util.UUID.randomUUID()}",name).commit())}) { refresh() }
        } }
        names.forEach { (id,name) -> panel(name) {
            label(StudyR4Presentation.quantity(members(id).count { member->books.any { it.name==member } }, "available publication"),17f)
            action("Browse collection") { collection=id;navigate("Library") }
            action("Delete collection") { confirm("Delete this collection and its membership references only? Publications and handwriting are kept.") {
                work({
                    check(collections.getString("name.$id",null)==name)
                    check(collections.edit().remove("name.$id").remove("members.$id").commit())
                }) { if(collection==id) collection=null; refresh() }
            } }
            action("Rename collection") { fields("Rename collection",listOf("Name" to name)) { values ->
                val next=runCatching { StudyR4Presentation.collectionName(values[0]) }.getOrNull()
                if(next==null || names.any { it.first!=id && it.second.equals(next,true) }) message("Enter a distinct collection name.")
                else work({check(collections.edit().putString("name.$id",next).commit())}) { refresh() }
            } }
        } }
        label("Collections organize references only; they never move or delete publications or handwriting.",17f)
    }
    private fun preferences() {
        val categories=listOf("Appearance","Library & storage","Reading","Tutor & Practice","Data & privacy","Recovery","About")
        if(!StudyR46Layout.settingsSplit(availableDp(),textScale)) {
            action("Section: $settingsPage") { choose("Settings section",categories) { settingsPage=categories[it];render() } }
            settingsDetail();return
        }
        val old=body
        val row=LinearLayout(this).apply { orientation=LinearLayout.HORIZONTAL;tag="study-r46-settings-split" }
        body.addView(row,LinearLayout.LayoutParams(-1,-2))
        val category=column()
        row.addView(category,LinearLayout.LayoutParams(dp((206*textScale).toInt()),-2).apply { marginEnd=dp(16) })
        categories.forEach { name ->
            category.addView(button(name,settingsPage==name) { settingsPage=name;render() },LinearLayout.LayoutParams(-1,-2).apply { bottomMargin=dp(9) })
        }
        val detail=column()
        row.addView(detail,LinearLayout.LayoutParams(0,-2,1f))
        body=detail
        try { settingsDetail() } finally { body=old }
    }
    private fun settingsDetail() {
        when(settingsPage){
            "Appearance"->appearance()
            "Library & storage"-> { label("${StudyR4Presentation.quantity(books.size, "publication")} · ${StudyR4Presentation.quantity(notes.size, "notebook")}",24f,true)
                action("Browse library") { navigate("Library") }; action("Manage collections") { navigate("Collections") }; action("Recovery options") { settingsPage="Recovery";render() } }
            "Reading"-> { label("Reader and handwriting settings",24f,true); appearance() }
            "Tutor & Practice"-> { label("Offline learning settings",24f,true); action("Learning preferences") { learning.preferences() };action("Practice") { navigate("Practice") } }
            "Data & privacy"->privacy()
            "Recovery"->recovery()
            "About"->about()
        }
    }
    private fun appearance() {
        label("Appearance",24f,true)
        action("Typography: ${preset.label}") {
            val presets=StudyR4Presentation.TextPreset.values()
            choose("Study typography",presets.map { it.label }) { index ->
                val chosen=presets[index]
                settings.edit().putString("text_preset",chosen.name).putBoolean("extra_large",chosen==StudyR4Presentation.TextPreset.EXTRA_LARGE).apply()
                render()
            }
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
    }
    private fun privacy() {
        label("Data & privacy",24f,true)
        if (lockEnabled) {
            action("Lock workspace now") { unlocked = false; showLocked() }
            action("Disable credential workspace lock") {
                confirm("Remove the optional Study shell lock after confirming the device credential. Learning encryption remains enabled.") { requestCredential(disable = true) }
            }
        } else action("Enable device-credential workspace lock") {
            confirm("Require the device screen-lock credential when this Study shell starts or is explicitly locked. This is an app access gate, not a credential-bound encryption key. It does not lock a reader already open or automatically lock when backgrounded.") { requestCredential() }
        }
        label("New learning writes use device-bound encryption. Books, ink, metadata and settings are not encrypted.",17f)
    }
    private fun recovery() {
        label("Recovery",24f,true)
        action("Export encrypted workspace content") {
            confirm("Back up books, native ink files, notebook metadata and protected learning data. Close the reader first. Reader positions, bookmarks, fonts, collection membership, edited author labels and settings are not included. Export uses extra private storage; select a trusted local provider.") { workspacePicker(true) }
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
    }
    private fun about() {
        label("About Vaachak Study",24f,true)
        label("Offline only · New learning writes use device-bound encryption. Earlier snapshots stay readable until upgraded. Books, ink, metadata and settings are not encrypted. Optional device-credential shell lock; no legacy vault migration. Reader: InkRead-derived AGPL-3.0-only.",17f)
    }
    internal fun choose(heading: String, options: List<String>, select: (Int)->Unit) {
        if(options.isEmpty()) { message("No available items"); return }
        AlertDialog.Builder(this, R.style.StudyDialog).setTitle(heading).setAdapter(studyChoiceAdapter(this,options.toTypedArray(),textScale)) { _,i -> if(!busy && allowed()) select(i) }.setNegativeButton("Cancel",null).create().showStudy(textScale)
    }
    internal fun chooseMany(heading:String, options:List<String>, selected:Set<Int> = emptySet(), done:(Set<Int>)->Unit) {
        val values=selected.toMutableSet()
        AlertDialog.Builder(this, R.style.StudyDialog).setTitle(heading).setMultiChoiceItems(options.toTypedArray(),BooleanArray(options.size){it in selected}) { _,i,on -> if(on) values.add(i) else values.remove(i) }
            .setNegativeButton("Cancel",null).setPositiveButton("Confirm") { _,_->if(!busy && allowed()) done(values.toSet()) }.create().showStudy(textScale)
    }
    internal fun fields(heading:String, specs:List<Pair<String,String>>, done:(List<String>)->Unit) {
        val c=column().apply{setPadding(dp(16),dp(8),dp(16),dp(8));isFocusableInTouchMode=true}
        val edits = specs.map { (hint, value) ->
            val edit = EditText(this).apply {
                id = View.generateViewId(); this.hint = hint; setText(value); isSaveEnabled = false
                textSize = 20f * textScale; minHeight = StudyR4Presentation.minimumTargetPx(60, resources.displayMetrics.density); minWidth = StudyR4Presentation.minimumTargetPx(56, resources.displayMetrics.density)
            }
            c.addView(TextView(this).apply {
                text = hint; textSize = 18f * textScale; setTextColor(Color.BLACK)
                labelFor = edit.id; setPadding(0, dp(8), 0, dp(4))
            })
            c.addView(edit)
            edit
        }
        val dialog=AlertDialog.Builder(this, R.style.StudyDialog).setTitle(heading).setView(ScrollView(this).apply{addView(c)}).setNegativeButton("Cancel",null)
            .setPositiveButton("Save") { _,_->if(!busy && allowed()) done(edits.map{it.text.toString()}) }.create()
        dialog.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN); c.requestFocus();dialog.showStudy(textScale)
    }
    internal fun confirm(text:String, done:()->Unit) { AlertDialog.Builder(this, R.style.StudyDialog).setMessage(text).setNegativeButton("Cancel",null).setPositiveButton("Confirm"){_,_->if(!busy && allowed())done()}.create().showStudy(textScale) }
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
        if (books.none { it.name==source.edition.documentId }) {
            label("Source publication unavailable",17f)
            offerExactRestore(source.edition.documentId)
        } else action(StudySourceNavigation.destination(source).label) { openSource(source) }
    }
    internal fun openSource(source:ReaderSourceAnchor) {
        val file = books.firstOrNull { it.name == source.edition.documentId }
        if (file == null) { message("Source publication unavailable"); return }
        val destination = StudySourceNavigation.destination(source)
        if (destination.choices.isNotEmpty()) {
            choose("Selected excerpts (original capture pages)", destination.choices.map { it.label }) { index ->
                open(file, destination.choices[index].locator)
            }
        } else open(file, destination.locator)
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
        if (loadedRoot != null && loadedRoot != currentRoot) {
            exactRestore=null; readerExcerpt = null; selectedDocument=null;collection=null;query="";libraryQuery="";notebookQuery="";offset=0
            learning.resetFocus();page="Home"
        }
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
        val intent=Intent(Intent.ACTION_OPEN_DOCUMENT).apply {addCategory(Intent.CATEGORY_OPENABLE);type="*/*";putExtra(Intent.EXTRA_MIME_TYPES,if(request==PICK_BOOK || request==PICK_RELINK) arrayOf("application/pdf","application/epub+zip","application/octet-stream") else arrayOf("application/json","text/plain","application/octet-stream"));addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)}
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
        exactRestore=null; readerExcerpt = null; loaded = false; loadedRoot = null; data = LearningSnapshot(emptyList()); files = emptyList(); notebookMetadata = emptyMap(); recoveredTitles = emptyMap()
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
            hint = hintText; textSize = 20f; isSaveEnabled = false
            inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
            filters = arrayOf(android.text.InputFilter.LengthFilter(128)); val targetHeight = StudyR4Presentation.minimumTargetPx(60, resources.displayMetrics.density); minHeight = targetHeight; minimumHeight = targetHeight; content.addView(this)
        }
        val first = password("Passphrase (12–128 characters)")
        val again = if (export) password("Confirm passphrase") else null
        val dialog = AlertDialog.Builder(this, R.style.StudyDialog).setTitle(if (export) "Protect backup" else "Unlock backup")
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
        dialog.showStudy(textScale)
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
                val destination = runCatching { StudyR410Routes.destination(data.getStringExtra(StudyR410Routes.EXTRA)) }.getOrNull()
                val validDestination = destination == StudyR410Routes.Destination.FLASHCARD ||
                    StudyR410Routes.exact(data.getStringExtra(StudyExcerpt.LOCATION))
                if (excerpt != null && destination != null && validDestination && books.any { it.name == excerpt.source.edition.documentId }) {
                    readerExcerpt = excerpt; excerptDestination = destination; learning.resetFocus(); page = destination.page; offset = 0
                    refresh()
                } else { discardReaderExcerpt();message("Reader excerpt unavailable");redraw() }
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
        if (requestCode==PICK_RELINK) {
            val pending=exactRestore
            exactRestore=null
            val uri=data?.data
            if(allowed() && resultCode==RESULT_OK && pending!=null && uri!=null) {
                work({
                    require(StudyWorkspace.root(this)==pending.first)
                    requireNotNull(contentResolver.openInputStream(uri)).use {
                        StudyFiles.admitExact(Books.dir(this),it,pending.second)
                    }
                }) { refresh() }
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
            PICK_CARDS -> {
                val deck=importDeck?:return;importDeck=null
                val root=loadedRoot
                work({ requireNotNull(contentResolver.openInputStream(uri)).use(LearningImport::cards) }) { cards ->
                    val examples=cards.take(5).joinToString("\n") { it.front.take(100) }
                    confirm("Validated ${StudyR4Presentation.quantity(cards.size, "card")}. Preview (up to five):\n$examples\n\nImport all cards into the selected deck?") {
                        work({require(root!=null && StudyWorkspace.root(this)==root);store.learning{cards.forEach{card(deck,it,now)}}}) { refresh() }
                    }
                }
            }
            PICK_QUESTIONS -> {
                val root=loadedRoot
                work({ requireNotNull(contentResolver.openInputStream(uri)).use(LearningImport::questions) }) { questions ->
                    val examples=questions.take(5).joinToString("\n") { it.prompt.take(100) }
                    confirm("Validated ${StudyR4Presentation.quantity(questions.size, "question")}. Preview (up to five):\n$examples\n\nImport all questions into the bank?") {
                        work({require(root!=null && StudyWorkspace.root(this)==root);store.learning{questions.forEach{question(it)}}}) { refresh() }
                    }
                }
            }
        }
    }
    private fun createExcerptNotebook(excerpt: StudyExcerpt) {
        fields("Linked notebook from selection", listOf("Notebook title" to "", "Pages (1–100)" to "20")) { values ->
            val name = values[0].trim().take(100)
            val count = values[1].toIntOrNull()
            if (name.isBlank() || count == null || count !in 1..100) { message("Enter a title and 1–100 pages");return@fields }
            val target = StudySourceNavigation.destination(excerpt.source).locator
            if (!StudyR410Routes.exact(target)) { message("Exact selection unavailable");return@fields }
            confirm("Create a new notebook linked to this exact selection? The source and existing handwriting are unchanged. Source location is stored in notebook metadata.") {
                work({
                    require(readerExcerpt == excerpt && excerptDestination == StudyR410Routes.Destination.NOTEBOOK)
                    val original = books.single { it.name == excerpt.source.edition.documentId }
                    StudyFiles.verifyEdition(original)
                    notebookStore.create(StudyNotebookStore.Record(name, original.name, target), count)
                }) { discardReaderExcerpt(); refresh() }
            }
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
    private var exactRestore:Pair<File,String>?=null
    private fun offerExactRestore(id:String) {
        if(!StudyFiles.isPublicationIdentity(id)) return
        action("Restore original publication") {
            val root=loadedRoot
            if(root!=null) {
                exactRestore=root to id
                openPicker(PICK_RELINK)
            }
        }
    }
    private companion object {const val PICK_RELINK=130;const val PICK_BOOK=120;const val PICK_CARDS=121;const val PICK_QUESTIONS=122;const val EXPORT_BACKUP=123;const val RESTORE_BACKUP=124;const val IMPORT_OLD_BACKUP=125;const val EXPORT_WORKSPACE=126;const val RESTORE_WORKSPACE=127;const val CONFIRM_CREDENTIAL=128;const val READER_RESULT=129;val worker=Executors.newSingleThreadExecutor()}
}
