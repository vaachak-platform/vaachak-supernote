/* SPDX-License-Identifier: AGPL-3.0-only */
package dev.jraghavan.inkread

import android.app.AlertDialog
import android.app.Instrumentation
import android.content.Intent
import android.os.SystemClock
import android.os.Bundle
import android.graphics.Rect
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import org.junit.Before
import org.vaachak.study.core.PageExcerptLocator
import org.vaachak.study.core.ReaderSourceAnchor
import org.vaachak.study.core.vault.*
import java.io.File
import java.util.concurrent.Callable
import java.util.concurrent.ExecutorService
import java.util.concurrent.TimeUnit

/**
 * Physical-device qualification of the actual reader, JNI, dialog actions and renderer.
 * Reflection is restricted to test-side adapters for private production paths; no synthetic
 * selection result or fake JNI is injected. Programmatic actions do not certify EMR gestures.
 */
class StudyReaderDeviceTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext

    @Before fun initializeQaAccessibility() {
        checkIsolation()
        StudyQaAccessibility.initialize(instrumentation)
    }

    private fun checkIsolation() {
        assertTrue(StudyVisualCapture.enabled() || Regex("org[.]vaachak[.]supernote[.]study[.]readerqa[.]r45deviceqa[.]run[0-9a-f]{12}").matches(context.packageName))
    }
    private fun fixture(name: String): File {
        checkIsolation()
        val out = instrumentation.context.assets.open(name).use { StudyFiles.admit(Books.dir(context), it) }
        StudyFiles.verifyEdition(out)
        return out
    }
    private fun field(obj: Any, name: String): Any? =
        obj.javaClass.getDeclaredField(name).apply { isAccessible = true }.get(obj)
    private fun call(obj: Any, name: String, vararg args: Any?): Any? =
        obj.javaClass.declaredMethods.single { it.name == name && it.parameterCount == args.size }
            .apply { isAccessible = true }.invoke(obj, *args)
    private fun onUi(block: () -> Unit) {
        instrumentation.runOnMainSync { block() }
        instrumentation.waitForIdleSync()
    }
    private fun until(label: String, condition: () -> Boolean) {
        val deadline = SystemClock.elapsedRealtime() + 90_000
        while (SystemClock.elapsedRealtime() < deadline) {
            if (condition()) return
            SystemClock.sleep(150)
        }
        fail("Timed out: $label")
    }
    private fun engine(a: ReaderActivity) = field(a, "engine") as ExecutorService
    private fun <T> native(a: ReaderActivity, block: (Long) -> T): T =
        engine(a).submit(Callable { block(field(a, "docHandle") as Long) }).get(90, TimeUnit.SECONDS)
    private fun open(file: File, source: String? = null): ReaderActivity {
        val intent = Intent(context, ReaderActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            .putExtra(ReaderActivity.EXTRA_BOOK_PATH, file.absolutePath)
            .putExtra(ReaderActivity.EXTRA_BOOK_ID, file.name)
        if (source != null) intent.putExtra(ReaderActivity.EXTRA_STUDY_EDITION, file.name)
            .putExtra(ReaderActivity.EXTRA_STUDY_SOURCE, source)
        val a = instrumentation.startActivitySync(intent) as ReaderActivity
        until("real reader opened publication") { (field(a, "docHandle") as Long) != 0L }
        native(a) { assertTrue(it != 0L) }
        instrumentation.waitForIdleSync()
        return a
    }
    private fun close(a: ReaderActivity) {
        if (!a.isFinishing) onUi {
            (field(a,"bottomBar") as BottomBarController).dismissControls()
            a.onBackPressed()
        }
        until("reader closed") { a.isDestroyed }
        assertTrue("engine shutdown", engine(a).awaitTermination(90, TimeUnit.SECONDS))
    }
    private fun jump(a: ReaderActivity, page: Int) {
        onUi { call(a, "postJump", page, null) }
        native(a) { assertEquals(page, NativeBridge.nativeCurrentPage(it)) }
        instrumentation.waitForIdleSync()
        assertEquals(page, field(a, "currentPage"))
    }
    private fun noInk(a: ReaderActivity) = native(a) {
        assertTrue(WireCodec.decodeStrokes(NativeBridge.nativeInkStrokesForDraw(it, NativeBridge.nativeCurrentPage(it))).isEmpty())
    }
    private fun segment(a: ReaderActivity, page: Int): PageExcerptLocator.Segment {
        jump(a, page)
        return native(a) {
            val locator = NativeBridge.nativeStudyFixedRange(it, page, 0f, 0f, 1f, 1f, false)
            val selection = WireCodec.decodeSelection(NativeBridge.nativeStudyRestoreFixedRange(it, locator))
            assertFalse(selection.isEmpty)
            assertTrue(selection.boxes.isNotEmpty())
            PageExcerptLocator.Segment(page, locator, selection.text.trim())
        }
    }
    private fun overlay(a: ReaderActivity, page: Int): Boolean = native(a) {
        @Suppress("UNCHECKED_CAST")
        val cache = field(a, "sourceOverlay") as StudySourceOverlay<List<SelBox>>
        cache.get(call(a, "sourceLayoutKey"), page)?.isNotEmpty() == true
    }

    @Test fun pdfActualMultiPageRestoration() {
        val file = fixture("outline.pdf")
        val initial = open(file)
        val segments = try {
            assertTrue((field(initial, "pageCount") as Int) >= 3)
            listOf(segment(initial, 0), segment(initial, 1))
        } finally { close(initial) }
        val anchor = PageExcerptLocator.encode(segments, true)
        val restored = open(file, anchor)
        try {
            assertEquals(0, field(restored, "currentPage"))
            assertTrue(overlay(restored, 0)); noInk(restored)
            StudyVisualCapture.shot(restored, "pdf-multipage-overlay")
            jump(restored, 1); assertTrue(overlay(restored, 1)); noInk(restored)
            StudyVisualCapture.shot(restored, "pdf-next-page-overlay")
            jump(restored, 2); assertFalse(overlay(restored, 2)); noInk(restored)
            jump(restored, 0); assertTrue(overlay(restored, 0)); noInk(restored)
        } finally { close(restored) }
        StudyFiles.verifyEdition(file)
    }

    private fun chooseWholeEpubPage(a: ReaderActivity, page: Int, label: String, frame: String? = null) {
        jump(a, page)
        val (selection, range) = native(a) {
            val selected = WireCodec.decodeSelection(NativeBridge.nativeTextInRect(it, page, 0f, 0f, 1f, 1f))
            assertFalse(selected.isEmpty); assertTrue(selected.boxes.isNotEmpty())
            val pins = NativeBridge.nativeSelectionPins(it, page, 0f, 0f, 1f, 1f)
            assertTrue(pins.isNotBlank())
            selected to "range:$pins"
        }
        chooseSelectionAction(a, selection, range, label, frame = frame)
    }

    private fun chooseSelectionAction(a: ReaderActivity, selection: Selection, range: String, label: String,
                                      captured: StudySelectionTarget? = null, frame: String? = null) {
        val lasso = field(a, "lasso")!!
        fun show() {
            val actual = captured ?: call(lasso, "target") as StudySelectionTarget
            call(lasso, "showTextSelectionActions", selection, actual, range)
        }
        fun select() {
            val dialog = field(lasso, "textDialog") as AlertDialog
            val list = dialog.listView
            val row = (0 until list.count).single { list.adapter.getItem(it).toString() == label }
            // Execute the real AlertDialog item callback; test is not a pen gesture simulation.
            assertTrue(list.performItemClick(list.adapter.getView(row, null, list), row, list.adapter.getItemId(row)))
        }
        if (frame != null && StudyVisualCapture.enabled()) {
            onUi { show() }
            StudyVisualCapture.shot(a,frame)
            onUi {
                // Compare the focused window with actual native glyph rows in screen coordinates.
                val decor = checkNotNull((field(lasso, "textDialog") as AlertDialog).window).decorView
                val panel = IntArray(2)
                val pageOrigin = IntArray(2)
                decor.getLocationOnScreen(panel)
                a.window.decorView.getLocationOnScreen(pageOrigin)
                assertTrue("Missing selection geometry", selection.boxes.isNotEmpty() && decor.height > 0)
                val bottom = selection.boxes.maxOf { call(a, "nToVy", it.y1) as Float } + pageOrigin[1]
                val top = selection.boxes.minOf { call(a, "nToVy", it.y0) as Float } + pageOrigin[1]
                assertTrue("Selection obscured by $frame", panel[1] >= bottom || panel[1] + decor.height <= top)
                select()
            }
        } else onUi { show();select() }
    }
    @Test fun epubActualContinuousDialog() {
        val file = fixture("sample.epub")
        val a = open(file)
        try {
            assertTrue("fixture must paginate across at least two pages", (field(a, "pageCount") as Int) >= 2)
            StudyVisualCapture.shot(a, "epub-reader")
            chooseWholeEpubPage(a, 0, "Start continuous EPUB excerpt (to page end)", "epub-selection-menu")
            until("continuous EPUB start accepted") {
                var size = 0
                onUi { size = (field(a, "continuousEpubDraft") as StudyContinuousEpubDraft).size }
                size == 1
            }
            chooseWholeEpubPage(a, 1, "Finish continuous EPUB excerpt (from page start)")
            until("continuous EPUB result closed reader") { a.isFinishing }
            until("continuous EPUB result completed") { a.isDestroyed }
            assertTrue(engine(a).awaitTermination(90, TimeUnit.SECONDS))
            assertEquals(0, (field(a, "continuousEpubDraft") as StudyContinuousEpubDraft).size)
        } finally {
            if (!a.isDestroyed) close(a)
        }
        StudyFiles.verifyEdition(file)
    }

    private fun currentTarget(a: ReaderActivity): StudySelectionTarget {
        var result: StudySelectionTarget? = null
        onUi { result = call(field(a, "lasso")!!, "target") as StudySelectionTarget }
        return requireNotNull(result)
    }

    private fun wholePdfSelection(a: ReaderActivity, page: Int): Pair<Selection, String> {
        jump(a, page)
        return native(a) { handle ->
            val locator = NativeBridge.nativeStudyFixedRange(handle, page, 0f, 0f, 1f, 1f, false)
            assertTrue(locator.startsWith("pdf-glyph-v1:$page:"))
            val selected = WireCodec.decodeSelection(NativeBridge.nativeStudyRestoreFixedRange(handle, locator))
            assertFalse(selected.isEmpty)
            assertTrue(selected.boxes.isNotEmpty())
            assertEquals(page, NativeBridge.nativeCurrentPage(handle))
            selected to locator
        }
    }

    private fun chooseWholePdfPage(a: ReaderActivity, page: Int, label: String, frame: String? = null): PageExcerptLocator.Segment {
        val (selection, locator) = wholePdfSelection(a, page)
        chooseSelectionAction(a, selection, locator, label, frame = frame)
        return PageExcerptLocator.Segment(page, locator, selection.text.trim())
    }

    private fun draftSizes(a: ReaderActivity): List<Int> {
        var sizes = emptyList<Int>()
        onUi {
            sizes = listOf((field(a, "pageExcerptDraft") as StudyPageExcerptDraft).size,
                (field(a, "continuousPdfDraft") as StudyContinuousPdfDraft).size,
                (field(a, "continuousEpubDraft") as StudyContinuousEpubDraft).size)
        }
        return sizes
    }
    private fun drainReader(a: ReaderActivity) {
        native(a) { assertTrue(it != 0L) }
        instrumentation.waitForIdleSync()
    }
    private fun openHome(): StudyHomeActivity {
        checkIsolation()
        val a = instrumentation.startActivitySync(Intent(context, StudyHomeActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) as StudyHomeActivity
        until("isolated Home loaded") {
            var ready = false
            onUi { ready = field(a, "loaded") == true && field(a, "busy") == false }
            ready
        }
        return a
    }
    private fun closeHome(a: StudyHomeActivity) {
        if (!a.isFinishing) onUi { a.finish() }
        until("Home closed") { a.isDestroyed }
    }

    /** Launch via the real Home startActivityForResult flow, rather than constructing a result. */
    private fun openFromHome(home: StudyHomeActivity, file: File): ReaderActivity {
        val monitor: Instrumentation.ActivityMonitor = instrumentation.addMonitor(ReaderActivity::class.java.name, null, false)
        val reader = try {
            onUi { call(home, "open", file, null) }
            instrumentation.waitForMonitorWithTimeout(monitor, 90_000) as? ReaderActivity
                ?: error("Home did not launch the reader")
        } finally { instrumentation.removeMonitor(monitor) }
        until("Home reader opened") { (field(reader, "docHandle") as Long) != 0L }
        drainReader(reader)
        return reader
    }

    @Test fun pdfActualContinuousReturnToHome() {
        val file = fixture("outline.pdf")
        val home = openHome()
        try {
            val reader = openFromHome(home, file)
            val segments = mutableListOf<PageExcerptLocator.Segment>()
            try {
                assertTrue((field(reader, "pageCount") as Int) >= 3)
                segments += chooseWholePdfPage(reader, 0, "Start continuous PDF excerpt (to page end)")
                until("PDF start accepted") { draftSizes(reader) == listOf(0, 1, 0) }
                segments += chooseWholePdfPage(reader, 1, "Include whole intervening PDF page")
                until("PDF intervening page accepted") { draftSizes(reader) == listOf(0, 2, 0) }
                segments += chooseWholePdfPage(reader, 2, "Finish continuous PDF excerpt (from page start)")
                until("PDF result closed reader") { reader.isDestroyed }
                assertTrue(engine(reader).awaitTermination(90, TimeUnit.SECONDS))
                assertEquals(listOf(0, 0, 0), draftSizes(reader))
                until("Home received actual immutable PDF excerpt") {
                    var ready = false
                    onUi { ready = home.readerExcerpt != null && field(home, "busy") == false }
                    ready
                }
                onUi {
                    val actual = requireNotNull(home.readerExcerpt)
                    val source = actual.source as ReaderSourceAnchor.Pdf
                    assertEquals(file.name, source.edition.documentId)
                    assertEquals(segments, PageExcerptLocator.decode(requireNotNull(source.glyphRange), true))
                    assertEquals(PageExcerptLocator.excerpt(segments), actual.text)
                    assertEquals("Flashcards", field(home, "page"))
                    home.discardReaderExcerpt()
                }
            } finally {
                if (!reader.isDestroyed) close(reader)
            }
        } finally { closeHome(home) }
        StudyFiles.verifyEdition(file)
    }

    @Test fun pdfFragmentAndContinuousClearAndReject() {
        val file = fixture("outline.pdf")
        val a = open(file)
        try {
            chooseWholePdfPage(a, 0, "Add selected page to excerpt", "pdf-selection-menu")
            assertEquals(listOf(1, 0, 0), draftSizes(a))
            chooseWholePdfPage(a, 0, "Start continuous PDF excerpt (to page end)")
            until("separate PDF draft accepted") { draftSizes(a) == listOf(1, 1, 0) }

            // The two-page skip is real navigation and must not append either draft.
            chooseWholePdfPage(a, 2, "Include whole intervening PDF page")
            drainReader(a)
            assertFalse(a.isFinishing)
            assertEquals(listOf(1, 1, 0), draftSizes(a))
            chooseWholePdfPage(a, 2, "Finish multi-page flashcard")
            assertFalse(a.isFinishing)
            assertEquals(listOf(1, 1, 0), draftSizes(a))

            chooseWholePdfPage(a, 2, "Clear multi-page excerpt")
            assertEquals(listOf(0, 0, 0), draftSizes(a))

            // A normal fragment draft can be recreated and finish after explicit clear.
            chooseWholePdfPage(a, 0, "Add selected page to excerpt")
            assertEquals(listOf(1, 0, 0), draftSizes(a))
            chooseWholePdfPage(a, 1, "Finish multi-page flashcard")
            until("fragment result closed reader") { a.isDestroyed }
            assertTrue(engine(a).awaitTermination(90, TimeUnit.SECONDS))
            assertEquals(listOf(0, 0, 0), draftSizes(a))
        } finally { if (!a.isDestroyed) close(a) }
        StudyFiles.verifyEdition(file)
    }

    @Test fun pdfActualStaleAndZoomRefusal() {
        val file = fixture("outline.pdf")
        val a = open(file)
        try {
            val (selection, locator) = wholePdfSelection(a, 0)
            val oldTarget = currentTarget(a)
            jump(a, 1)
            chooseSelectionAction(a, selection, locator, "Start continuous PDF excerpt (to page end)", oldTarget)
            drainReader(a)
            assertEquals(listOf(0, 0, 0), draftSizes(a))

            val (_, currentLocator) = wholePdfSelection(a, 1)
            onUi { call(a, "zoomBy", 1.5f) }
            drainReader(a)
            val zoomed = currentTarget(a)
            assertTrue(zoomed.zoom > 1f)
            // Negative-path boundary test: no user menu offers a valid full-page
            // range at this zoom. Pass the prior real range to the real guarded
            // callback to assert that it cannot mutate a draft.
            onUi { call(a, "continuousPdf", zoomed, currentLocator, StudyContinuousPdfDraft.Step.START) }
            drainReader(a)
            assertEquals(listOf(0, 0, 0), draftSizes(a))
            assertFalse(a.isFinishing)

            onUi { call(a, "zoomBy", 1f / zoomed.zoom) }
            drainReader(a)
            assertEquals(1f, currentTarget(a).zoom, 0.001f)
            chooseWholePdfPage(a, 1, "Start continuous PDF excerpt (to page end)")
            until("normal fit accepts new capture") { draftSizes(a) == listOf(0, 1, 0) }
            chooseWholePdfPage(a, 1, "Clear multi-page excerpt")
            assertEquals(listOf(0, 0, 0), draftSizes(a))
        } finally { close(a) }
        StudyFiles.verifyEdition(file)
    }

    private fun descendants(root: AccessibilityNodeInfo): List<AccessibilityNodeInfo> {
        val result = mutableListOf(root)
        for (i in 0 until root.childCount) root.getChild(i)?.let { result.addAll(descendants(it)) }
        return result
    }
    private fun activeNodes(): List<AccessibilityNodeInfo> =
        StudyQaAccessibility.activeRoot(instrumentation)?.let(::descendants) ?: emptyList()
    private fun waitForNodes(label: String, select: (List<AccessibilityNodeInfo>) -> Boolean): List<AccessibilityNodeInfo> {
        var nodes = emptyList<AccessibilityNodeInfo>()
        until(label) {
            nodes = activeNodes()
            select(nodes)
        }
        return nodes
    }
    private fun clickAccessible(text: String) {
        val nodes = waitForNodes("visible $text action") { items ->
            items.any { it.text?.toString() == text && it.isClickable && it.isVisibleToUser }
        }
        assertTrue(nodes.first { it.text?.toString() == text && it.isClickable && it.isVisibleToUser }
            .performAction(AccessibilityNodeInfo.ACTION_CLICK))
        instrumentation.waitForIdleSync()
    }

    /** Exercise real labeled form controls through Android's accessibility tree.
     * No learning data is saved; the test callback only records synthetic inputs. */
    @Test fun homeFieldsAccessibleSaveAndCancel() {
        val home = openHome()
        val prefs = context.getSharedPreferences("study_ui", android.content.Context.MODE_PRIVATE)
        val original = prefs.getBoolean("extra_large", false)
        val labels = listOf("QA notebook title", "QA page count")
        val defaults = listOf("R3.3 synthetic title", "3")
        try {
            for (large in listOf(false, true)) {
                var saved: List<String>? = null
                onUi {
                    assertTrue(prefs.edit().putBoolean("extra_large", large).commit())
                    home.fields("R3.3 synthetic form", labels.zip(defaults)) { saved = it }
                }
                val controls = waitForNodes("two accessible editable controls") { list ->
                    list.count { it.className?.toString() == "android.widget.EditText" && it.isVisibleToUser } == 2
                }.filter { it.className?.toString() == "android.widget.EditText" && it.isVisibleToUser }
                assertEquals(2, controls.size)
                for (i in controls.indices) {
                    val control = controls[i]
                    assertEquals(defaults[i], control.text?.toString())
                    assertEquals(labels[i], control.labeledBy?.text?.toString())
                    val bounds = Rect().also { control.getBoundsInScreen(it) }
                    assertTrue("minimum touch target height", bounds.height() >= home.dp(60))
                    assertTrue("minimum touch target width", bounds.width() >= home.dp(56))
                }
                if (!large) {
                    val args = Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, "Edited synthetic title") }
                    assertTrue(controls[0].performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args))
                    clickAccessible("Save")
                    until("form Save returned actual controls") {
                        var result: List<String>? = null
                        onUi { result = saved }
                        result == listOf("Edited synthetic title", "3")
                    }
                } else {
                    clickAccessible("Cancel")
                    until("Cancel dismissed synthetic form") {
                        activeNodes().none { it.text?.toString() == "R3.3 synthetic form" }
                    }
                    onUi { assertNull("cancel must not dispatch saved data", saved) }
                }
            }
        } finally {
            onUi { prefs.edit().putBoolean("extra_large", original).commit() }
            closeHome(home)
        }
    }

    private fun buttons(view:android.view.View):List<android.widget.Button> =
        if(view is android.widget.Button) listOf(view)
        else if(view is android.view.ViewGroup) (0 until view.childCount).flatMap{buttons(view.getChildAt(it))}
        else emptyList()

    @Test fun r4NavigationAndTypography() {
        val home=openHome()
        val prefs=context.getSharedPreferences("study_ui",android.content.Context.MODE_PRIVATE)
        val old=prefs.getString("text_preset",null)
        val oldExtra=prefs.getBoolean("extra_large",false)
        try {
            onUi {
                for(preset in StudyR4Presentation.TextPreset.values()) {
                    assertTrue(prefs.edit().putString("text_preset",preset.name).commit())
                    assertEquals(preset==StudyR4Presentation.TextPreset.EXTRA_LARGE,home.extra)
                    for(entry in StudyR4Presentation.DESTINATIONS) {
                        home.navigate(entry.route)
                        val views=buttons(home.window.decorView)
                        val rail=views.take(6)
                        assertEquals(StudyR4Presentation.DESTINATIONS.map{it.label},rail.map{it.text.toString()})
                        assertEquals(listOf(entry.label),rail.filter{it.isSelected}.map{it.text.toString()})
                        rail.forEach{control->
                            assertTrue(control.minHeight>=home.dp(60))
                            assertTrue(control.minWidth>=home.dp(56))
                        }
                    }
                }
                home.navigate("Flashcards")
                assertEquals("Practice",buttons(home.window.decorView).take(6).single{it.isSelected}.text.toString())
                home.onBackPressed()
                assertEquals("Practice",field(home,"page"))
                home.navigate("Planner")
                assertEquals("Tutor",buttons(home.window.decorView).take(6).single{it.isSelected}.text.toString())
                // A malformed route must fail closed without changing the active Study screen.
                try {
                    StudyR4Presentation.destination("unsupported-qa-route")
                    fail("An unknown Study destination was accepted")
                } catch (invalid: IllegalArgumentException) {
                    assertEquals("Unknown Study route",invalid.message)
                }
                assertEquals("Planner",field(home,"page"))
                // Check the real presentation policy on ART for recovered/legacy entries
                // with no usable metadata. These are policy tests, not captured UI frames.
                assertEquals("Notebook · 12345678", StudyR46Layout.visibleTitle(null,
                    "notebook-12345678-1234-1234-1234-123456789abc.pdf"))
                assertEquals("lecture notes", StudyR46Layout.visibleTitle(null,"lecture notes.pdf"))
                assertEquals("Untitled PDF · aaaaaaaa", StudyR46Layout.visibleTitle(null,"a".repeat(64)+".pdf"))
            }
        } finally {
            onUi { assertTrue(prefs.edit().apply{ if(old==null)remove("text_preset")else putString("text_preset",old) }.putBoolean("extra_large",oldExtra).commit()) }
            closeHome(home)
        }
    }

    @Test fun r4CatalogAndSourceDetails() {
        val file=fixture("outline.pdf")
        val home=openHome()
        try {
            onUi {
                home.navigate("Library")
                assertTrue(buttons(home.window.decorView).any{it.text.toString()=="Details"})
                val prior=field(home,"selectedDocument")
                home.javaClass.getDeclaredField("selectedDocument").apply{isAccessible=true}.set(home,file.name)
                home.navigate("Document details")
                val labels=buttons(home.window.decorView).map{it.text.toString()}
                assertTrue("Read" in labels)
                assertTrue("Collection membership" in labels)
                assertTrue("New linked notebook" in labels)
                assertTrue("Edition details" in labels)
                home.onBackPressed()
                assertEquals("Library",field(home,"page"))
                home.javaClass.getDeclaredField("selectedDocument").apply{isAccessible=true}.set(home,prior)
            }
        } finally { closeHome(home) }
        StudyFiles.verifyEdition(file)
    }


    // Real Android Views, dialogs, production encrypted store, and native source handoffs.
    // Programmatic button actions are semantic tests, not claims about pen or screen geometry.
    private fun r42Settle(home: StudyHomeActivity) {
        val worker = StudyHomeActivity::class.java.getDeclaredField("worker").apply { isAccessible = true }
            .get(null) as ExecutorService
        until("R4.2 real Home worker idle") {
            worker.submit {}.get(90, TimeUnit.SECONDS)
            var ready = false
            onUi { ready = home.isFinishing || home.isDestroyed ||
                (field(home, "loaded") == true && field(home, "busy") == false) }
            ready
        }
    }

    private fun r42Views(root: android.view.View): List<android.view.View> =
        listOf(root) + if (root is android.view.ViewGroup)
            (0 until root.childCount).flatMap { r42Views(root.getChildAt(it)) } else emptyList()
    private fun r42Labels(home: StudyHomeActivity): List<String> {
        var labels = emptyList<String>()
        onUi { labels = r42Views(home.window.decorView).filterIsInstance<android.widget.TextView>()
            .map { it.text.toString() } }
        return labels
    }
    private fun r42Has(home: StudyHomeActivity, text: String) {
        assertTrue("Missing actual View text: $text", text in r42Labels(home))
    }
    private fun r42Absent(home: StudyHomeActivity, text: String) {
        assertFalse("Unexpected actual View text: $text", text in r42Labels(home))
    }
    private fun r42Tap(home: StudyHomeActivity, text: String, scope: android.view.View? = null) {
        onUi {
            val control = buttons(scope ?: home.window.decorView).firstOrNull { it.text.toString() == text }
                ?: error("Missing actual action: $text")
            assertTrue(control.isEnabled && control.isAttachedToWindow)
            assertTrue(control.performClick())
        }
        r42Settle(home)
    }
    private fun r42Prefix(home: StudyHomeActivity, prefix: String): String {
        var label = ""
        onUi { label = buttons(home.window.decorView).single { it.text.toString().startsWith(prefix) }.text.toString() }
        return label
    }
    private fun r42Navigate(home: StudyHomeActivity, route: String) {
        onUi { home.navigate(route) }
        r42Settle(home)
    }
    private fun r42Details(home: StudyHomeActivity, title: String) {
        var card: android.view.View? = null
        onUi {
            val heading = r42Views(home.body).filterIsInstance<android.widget.TextView>()
                .first { it.text.toString() == title }
            card = heading.parent as android.view.View
        }
        r42Tap(home, "Details", requireNotNull(card))
    }

    // Framework AlertDialogs are operated via the real API27 accessibility tree.
    private fun r42DialogAction(home: StudyHomeActivity, label: String) {
        var clicked = false
        until("R4.2 dialog action $label") {
            val nodes = activeNodes()
            val match = nodes.firstOrNull { it.text?.toString()?.equals(label, ignoreCase = true) == true && it.isVisibleToUser }
            var target = match
            while (target != null && !target.isClickable) target = target.parent
            if (target != null && target.isVisibleToUser && target.isEnabled) {
                if(target.className?.toString()=="android.widget.Button") {
                    val b=Rect();target.getBoundsInScreen(b)
                    val density=home.resources.displayMetrics.density
                    if(b.width()<kotlin.math.ceil(56.0*density).toInt() || b.height()<kotlin.math.ceil(60.0*density).toInt())return@until false
                }
                clicked = target.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            }
            if (!clicked) {
                nodes.firstOrNull { it.isVisibleToUser && it.isScrollable &&
                    (it.actionList.any { a -> a.id == AccessibilityNodeInfo.ACTION_SCROLL_FORWARD }) }
                    ?.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)
            }
            clicked
        }
        instrumentation.waitForIdleSync()
        r42Settle(home)
    }
    private fun r42Form(home: StudyHomeActivity, vararg values: String) {
        fun controls() = activeNodes().filter { it.className?.toString() == "android.widget.EditText" }
        until("R4.2 actual form with ${values.size} fields") { controls().size == values.size }
        values.forEachIndexed { i, value ->
            val control = controls()[i]
            if (!control.isVisibleToUser) {
                control.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SHOW_ON_SCREEN.id)
                instrumentation.waitForIdleSync()
            }
            val args = Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, value) }
            assertTrue("Set real field ${i + 1}", controls()[i].performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args))
        }
        r42DialogAction(home, "Save")
    }
    private fun r42DialogText(part: String) {
        waitForNodes("R4.2 dialog message $part") { nodes -> nodes.any { it.text?.toString()?.contains(part) == true } }
    }
    private fun r42Store(): LocalLearningStore {
        checkIsolation()
        return LocalLearningStore(File(StudyWorkspace.root(context), "study-learning/v1.bin"), AndroidLearningKey)
    }
    private fun r42SeedCard(deckName: String, prompt: String, source: ReaderSourceAnchor? = null): java.util.UUID {
        return r42Store().learning {
            deck(deckName)
            val id = snapshot.decks.single { (it.content as LearningDeck).name == deckName }.id
            card(id, CardDraft(prompt, "R42 synthetic answer", source), 0)
            id
        }
    }
    private fun r42SeedQuestions(topic: String, count: Int) {
        r42Store().learning {
            repeat(count) { n ->
                question(QuestionDraft(topic, QuestionType.SINGLE, "$topic question ${n + 1}",
                    QuestionChoices(listOf("Correct option", "Wrong option"), setOf(0)), "$topic explanation ${n + 1}"))
            }
        }
    }
    private fun r42PickDeck(home: StudyHomeActivity, deck: String) {
        val current = r42Prefix(home, "Deck: ")
        if (current != "Deck: $deck") {
            r42Tap(home, current); r42DialogAction(home, deck)
        }
        r42Has(home, "Deck: $deck")
    }
    private fun r42Reader(home: StudyHomeActivity, file: File, trigger: () -> Unit, check: (ReaderActivity) -> Unit = {}) {
        val monitor = instrumentation.addMonitor(ReaderActivity::class.java.name, null, false)
        val reader = try {
            trigger()
            instrumentation.waitForMonitorWithTimeout(monitor, 90_000) as? ReaderActivity
                ?: error("Actual source reader did not launch")
        } finally { instrumentation.removeMonitor(monitor) }
        try {
            until("R4.2 actual source reader opened") { (field(reader, "docHandle") as Long) != 0L }
            drainReader(reader)
            assertEquals(file.name, reader.intent.getStringExtra(ReaderActivity.EXTRA_BOOK_ID))
            assertEquals(file.absolutePath, reader.intent.getStringExtra(ReaderActivity.EXTRA_BOOK_PATH))
            check(reader)
        } finally { close(reader) }
        r42Settle(home)
    }
    private fun r42Resume(home: StudyHomeActivity): StudyHomeActivity {
        until("R4.2 saved Home finished") { home.isDestroyed }
        return openHome()
    }
    private fun r42Import(home: StudyHomeActivity, action: String, file: File) {
        // Return only a private synthetic fixture; never open the personal document picker.
        val filter = android.content.IntentFilter(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            addDataType("*/*")
        }
        val result = Instrumentation.ActivityResult(android.app.Activity.RESULT_OK,
            Intent().setData(android.net.Uri.fromFile(file)))
        val monitor = instrumentation.addMonitor(filter, result, true)
        try {
            r42Tap(home, action)
            until("R4.2 actual document intent intercepted") { monitor.hits == 1 }
            r42Settle(home)
        } finally { instrumentation.removeMonitor(monitor) }
    }

    /** Use only the isolated QA cache URI; never launch the system picker or commit backup work.
     * The secure passphrase dialog must be exercised by the independent physical coverage lane. */
    private fun r4311CancelBackupPassphrase(home: StudyHomeActivity, action: String, export: Boolean) {
        checkIsolation()
        val fixture = File(context.cacheDir, "r4311-cancelled-backup.bin").apply { writeText("Original synthetic fixture") }
        val original = fixture.readBytes()
        val snapshot = File(StudyWorkspace.root(context),"study-learning/v1.bin")
        val before = snapshot.readBytes()
        val filter = android.content.IntentFilter(if(export) Intent.ACTION_CREATE_DOCUMENT else Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            addDataType("application/octet-stream")
        }
        val result = Instrumentation.ActivityResult(android.app.Activity.RESULT_OK,
            Intent().setData(android.net.Uri.fromFile(fixture)))
        val monitor = instrumentation.addMonitor(filter,result,true)
        try {
            r42Tap(home,action)
            r42DialogAction(home,"Confirm")
            until("R4.3.1.1 isolated backup picker result delivered") { monitor.hits == 1 }
            val expected = if(export) 2 else 1
            val fields = waitForNodes("Secure backup password controls") { nodes ->
                nodes.count { it.className?.toString()=="android.widget.EditText" && it.isPassword && it.isVisibleToUser } == expected
            }.filter { it.className?.toString()=="android.widget.EditText" && it.isPassword && it.isVisibleToUser }
            val minimum = kotlin.math.ceil(60.0*home.resources.displayMetrics.density.toDouble()).toInt()
            for (control in fields) {
                val bounds=Rect();control.getBoundsInScreen(bounds)
                assertTrue("Actual password field below 60dp: ${bounds.height()} < $minimum px",bounds.height()>=minimum)
            }
            // Cancel with no password entered. Do not capture this FLAG_SECURE dialog.
            r42DialogAction(home,"Cancel")
            until("Secure backup dialog dismissed") { activeNodes().none { it.isPassword } }
            assertArrayEquals(original,fixture.readBytes())
            assertArrayEquals(before,snapshot.readBytes())
            r42Has(home,"Export encrypted workspace content")
        } finally { instrumentation.removeMonitor(monitor) }
    }

    @Test fun r42ActualCatalogCollectionsAndLinkedNotes() {
        checkIsolation()
        val generated = (1..13).map { i ->
            StudyFiles.admit(Books.dir(context), java.io.ByteArrayInputStream(StudyFiles.notebookPdf(i + 10))).also {
                Books.setMeta(context, it.name, "R42 catalog ${i.toString().padStart(2, '0')}", "R42 catalog author", i + 10)
            }
        }
        val first = generated.first()
        val ep = fixture("sample.epub")
        Books.setMeta(context, ep.name, "R42 catalog EPUB", "R42 electronic author", 4)
        Books.setPage(context, first.name, 0); Books.setProgress(context, first.name, 37)
        val notes = StudyNotebookStore(Books.dir(context), File(StudyWorkspace.root(context), "study-notebook-meta"))
        val linked = notes.create(StudyNotebookStore.Record("R42 linked notes", first.name, "pdf-page:1"), 2)
        val relinkBytes=StudyFiles.notebookPdf(71)
        val missingId=StudyFiles.hashStream(java.io.ByteArrayInputStream(relinkBytes))+".pdf"
        val missing = notes.create(StudyNotebookStore.Record("R42 missing source notes", missingId, "pdf-page:0"), 1)
        if (StudyVisualCapture.enabled()) {
            // Real recency sort with explicit values, independent of random notebook IDs.
            Books.setLastOpened(context, linked.name, 1_000L)
            Books.setLastOpened(context, missing.name, 2_000L)
            check(Books.lastOpened(context, missing.name) > Books.lastOpened(context, linked.name))
        }
        val linkedBytes = linked.readBytes()
        val missingBytes = missing.readBytes()
        val originals = (generated + ep).associateWith { it.readBytes() }
        r42SeedCard("R42 linked deck", "R42 linked source card", ReaderSourceAnchor.Pdf(
            org.vaachak.study.core.ReaderEdition("local", first.name, first.nameWithoutExtension), 1, true))
        Books.pushRecent(context, first.name, first.absolutePath)
        val home = openHome()
        try {
            r42Has(home, "R42 catalog 01"); r42Has(home, "R42 linked notes")
            StudyVisualCapture.shot(home, "today-populated")
            r42Tap(home, "Library"); r42Tap(home, "Search"); r42Form(home, "R42 catalog")
            r42Has(home, "14 publications"); r42Has(home, "Showing 1–12 of 14")
            StudyVisualCapture.shot(home, "library-catalog-grid")
            r42Tap(home, "Next 12"); r42Has(home, "Showing 13–14 of 14")
            StudyVisualCapture.shot(home, "library-page-two")
            r42Tap(home, "Previous 12"); r42Has(home, "Showing 1–12 of 14")
            r42Tap(home, "Format: All"); r42DialogAction(home, "EPUB"); r42Has(home, "1 publication")
            StudyVisualCapture.shot(home, "library-epub-filter")
            r42Details(home, "R42 catalog EPUB"); r42Tap(home, "Inspect saved layout ink")
            StudyVisualCapture.shot(home, "epub-ink-inventory")
            r42DialogText("Preserved ink partitions"); r42DialogAction(home, "Close")
            r42Tap(home, "Back to Library"); r42Tap(home, "Format: EPUB"); r42DialogAction(home, "All")
            r42Tap(home, "Clear search"); r42Tap(home, "Search"); r42Form(home, "R42 catalog author")
            r42Has(home, "13 publications"); r42Tap(home, "Clear search")
            r42Tap(home, "Sort: Title"); r42Has(home, "Sort: Recently opened")
            val view = r42Prefix(home, "View: ")
            r42Tap(home, view);
            StudyVisualCapture.shot(home, "library-alternate-view")
            r42Tap(home, r42Prefix(home, "View: "))
            r42Tap(home, "Search"); r42Form(home, "R42 catalog 01")
            r42Details(home, "R42 catalog 01")
            r42Has(home, "Page 1 of 11 · 37%"); r42Has(home, "1 linked card")
            StudyVisualCapture.shot(home, "document-details")
            r42Tap(home, "Edition details"); r42DialogText(first.name); r42DialogAction(home, "Close")
            r42Tap(home, "Edit title and author"); r42Form(home, "", "Ignored")
            r42Has(home, "R42 catalog 01")
            StudyVisualCapture.awaitTransientFeedback()
            r42Tap(home, "Edit title and author"); r42Form(home, "R42 catalog 01 renamed", "R42 edited author")
            r42Has(home, "R42 catalog 01 renamed"); r42Has(home, "R42 edited author")
            StudyVisualCapture.shot(home, "document-edited", expectedText = "R42 edited author")
            r42Tap(home, "Edit title and author"); r42Form(home, "R42 catalog 01 renamed", "")
            r42Has(home, "R42 catalog author")
            r42Tap(home, "Open flashcards"); r42PickDeck(home, "R42 linked deck")
            r42Has(home, "R42 linked source card")
            r42Tap(home, "Library"); r42Details(home, "R42 catalog 01 renamed")
            r42Tap(home, "Collection membership")
            r42Tap(home, "Back to Library"); r42Tap(home, "Clear search"); r42Tap(home, "Manage collections")
            val collections = StudyWorkspace.prefs(context, "study_collections_v1")
            val collectionNamesBefore = collections.all.filterKeys { it.startsWith("name.") }
            // Submit an actual invalid name and prove the reference store remains unchanged.
            r42Tap(home, "Create collection"); r42Form(home, "   ")
            assertEquals(collectionNamesBefore,collections.all.filterKeys { it.startsWith("name.") })
            r42Has(home,"Create collection")
            StudyVisualCapture.awaitTransientFeedback()
            r42Tap(home, "Create collection"); r42Form(home, "R42 reading list")
            r42Tap(home, "Create collection"); r42Form(home, "R42 READING LIST")
            assertEquals(1, collections.all.keys.count { it.startsWith("name.") })
            StudyVisualCapture.awaitTransientFeedback()
            val namesBeforeRename = collections.all.filterKeys { it.startsWith("name.") }
            r42Tap(home, "Rename collection"); r42Form(home, "   ")
            assertEquals(namesBeforeRename,collections.all.filterKeys { it.startsWith("name.") })
            r42Has(home,"R42 reading list")
            StudyVisualCapture.awaitTransientFeedback()
            r42Tap(home, "Rename collection"); r42Form(home, "R42 revised list")
            StudyVisualCapture.shot(home, "collections-managed")
            r42Tap(home, "Browse collection"); r42Has(home, "0 publications")
            r42Tap(home, "Collection: R42 revised list"); r42DialogAction(home, "All publications")
            r42Tap(home, "Search"); r42Form(home, "R42 catalog 01"); r42Details(home, "R42 catalog 01 renamed")
            r42Tap(home, "Collection membership"); r42DialogAction(home, "R42 revised list"); r42DialogAction(home, "Confirm")
            val id = collections.all.keys.single { it.startsWith("name.") }.removePrefix("name.")
            assertEquals(setOf(first.name), collections.getStringSet("members.$id", emptySet()))
            StudyVisualCapture.shot(home, "collection-membership")
            r42Tap(home, "Back to Library"); r42Tap(home, "Collection: All publications"); r42DialogAction(home, "R42 revised list")
            r42Has(home, "1 publication")
            r42Tap(home, "Collection: R42 revised list"); r42DialogAction(home, "All publications")
            r42Tap(home,"Today"); r42Tap(home,"Collection: R42 revised list")
            r42Has(home, "1 publication"); r42Details(home, "R42 catalog 01 renamed")
            r42Tap(home, "Collection membership"); r42DialogAction(home, "R42 revised list"); r42DialogAction(home, "Confirm")
            assertTrue(collections.getStringSet("members.$id", emptySet())!!.isEmpty())
            r42Tap(home,"Back to Library");r42Tap(home,"Manage collections");r42Tap(home,"Delete collection")
            r42DialogAction(home,"Cancel");r42Has(home,"R42 revised list")
            r42Tap(home,"Delete collection");r42DialogAction(home,"Confirm")
            assertFalse(collections.contains("name.$id"));assertFalse(collections.contains("members.$id"))
            r42Tap(home, "Notes")
            val entriesBeforeNotebook=Books.list(context).map{it.name}.toSet()
            r42Tap(home,"New notebook")
            r42DialogText("Notebook title")
            r42DialogAction(home,"Cancel")
            assertEquals(entriesBeforeNotebook,Books.list(context).map{it.name}.toSet())
            r42Has(home,"New notebook")
            r42Details(home, "R42 linked notes")
            StudyVisualCapture.shot(home, "note-linked-detail")
            r42Tap(home, "Rename"); r42Form(home, "R42 renamed notes")
            r42Has(home, "R42 renamed notes")
            StudyVisualCapture.shot(home, "note-renamed")
            r42Reader(home, first, { r42Tap(home, "Return to R42 catalog 01 renamed") }) {
                until("R4.2 linked source restored to page 2") { field(it,"currentPage") == 1 }
            }
            r42Tap(home, "Back to Notes"); r42Details(home, "R42 missing source notes"); r42Has(home, "Linked publication unavailable")
            StudyVisualCapture.shot(home, "note-source-unavailable")
            val relinkWrong=File(context.cacheDir,"r49-wrong.pdf").apply{writeBytes(StudyFiles.notebookPdf(72))}
            val relinkRight=File(context.cacheDir,"r49-right.pdf").apply{writeBytes(relinkBytes)}
            val restored=File(Books.dir(context),missingId)
            r42Import(home,"Restore original publication",relinkWrong);assertFalse(restored.exists())
            StudyVisualCapture.awaitTransientFeedback()
            // Exercise the same exact-edition restoration from a learning source link.
            r42SeedCard("R49 missing source deck","R49 missing source card",ReaderSourceAnchor.Pdf(
                org.vaachak.study.core.ReaderEdition("local",missingId,missingId.removeSuffix(".pdf")),0,true))
            onUi{home.refresh()};r42Settle(home)
            r42Tap(home,"Practice");r42Tap(home,"Decks and flashcards");r42PickDeck(home,"R49 missing source deck")
            r42Has(home,"Source publication unavailable")
            r42Import(home,"Restore original publication",relinkRight)
            r42Tap(home,"Notes");r42Details(home,"R42 missing source notes")
            assertArrayEquals(relinkBytes,restored.readBytes());StudyFiles.verifyEdition(restored)
            assertEquals(missingId,notes.read(missing.name)!!.sourceId)
            assertEquals("pdf-page:0",notes.read(missing.name)!!.target)
            assertTrue(r42Labels(home).any{it.startsWith("Return to ")})
            assertEquals("R42 renamed notes", notes.read(linked.name)!!.title)
            assertEquals(first.name, notes.read(linked.name)!!.sourceId)
            assertEquals("pdf-page:1", notes.read(linked.name)!!.target)
            assertArrayEquals(linkedBytes, linked.readBytes()); assertArrayEquals(missingBytes, missing.readBytes())
            originals.forEach { (file, bytes) -> assertArrayEquals(bytes,file.readBytes()); StudyFiles.verifyEdition(file) }
        } finally { closeHome(home) }
    }

    @Test fun r42ActualSettingsAndFlashcardImports() {
        val id = r42SeedCard("R42 review deck", "R42 review prompt")
        val home = openHome()
        val settings = context.getSharedPreferences("study_ui", 0)
        val old = settings.getString("text_preset", null)
        val oldExtra = settings.getBoolean("extra_large", false)
        try {
            r42Tap(home, "Settings")
            r42Tap(home, r42Prefix(home, "Typography: ")); r42DialogAction(home, "Large")
            assertEquals("LARGE", settings.getString("text_preset", null))
            r42Tap(home, "Typography: Large"); r42DialogAction(home, "Extra Large")
            assertTrue(settings.getBoolean("extra_large", false))
            r42Tap(home, "Typography: Extra Large"); r42DialogAction(home, "Standard")
            r42Tap(home, "Data & privacy"); r42Has(home, "Enable device-credential workspace lock")
            StudyVisualCapture.shot(home, "settings-privacy")
            r42Tap(home, "Recovery"); r42Has(home, "Export encrypted workspace content")
            StudyVisualCapture.shot(home, "settings-recovery")
            val rootBeforeExport=StudyWorkspace.root(context)
            val learningBeforeExport=File(rootBeforeExport,"study-learning/v1.bin").readBytes()
            r42Tap(home,"Export encrypted workspace content")
            r42DialogText("Reader positions, bookmarks, fonts")
            r42DialogAction(home,"Cancel")
            assertEquals(rootBeforeExport,StudyWorkspace.root(context))
            assertArrayEquals(learningBeforeExport,File(rootBeforeExport,"study-learning/v1.bin").readBytes())
            r42Has(home,"Export encrypted workspace content")
            r4311CancelBackupPassphrase(home,"Export protected learning backup",true)
            r4311CancelBackupPassphrase(home,"Restore protected learning backup",false)
            r42Tap(home, "About"); r42Has(home, "About Vaachak Study")
            StudyVisualCapture.shot(home, "settings-about")
            r42Tap(home, "Practice"); r42Tap(home, "Decks and flashcards"); r42PickDeck(home, "R42 review deck")
            StudyVisualCapture.shot(home, "flashcards-deck")
            r42Tap(home, "Review due in this deck"); r42Has(home, "R42 review prompt"); r42Absent(home, "R42 synthetic answer")
            StudyVisualCapture.shot(home, "flashcard-before-reveal")
            r42Tap(home, "Reveal answer"); r42Has(home, "R42 synthetic answer")
            StudyVisualCapture.shot(home, "flashcard-revealed")
            r42Tap(home, r42Prefix(home, "Good · ")); r42Has(home, "Review complete"); r42Tap(home, "Done")
            assertTrue((r42Store().read().cards.single { (it.content as LearningCard).deck == id }.content as LearningCard).schedule.dueAt > System.currentTimeMillis())
            val revisedDeck=r42SeedCard("R49 revision deck","R49 old question")
            onUi{home.refresh()};r42Settle(home);r42PickDeck(home,"R49 revision deck")
            r42Tap(home,"Review due in this deck");r42Tap(home,"Reveal answer")
            val old=r42Store().read().cards.single{(it.content as LearningCard).deck==revisedDeck}
            val previous=old.content as LearningCard
            r42Store().learning{card(previous.deck,CardDraft("R49 revised question","R49 revised answer",previous.draft.source),System.currentTimeMillis(),old)}
            onUi{home.refresh()};r42Settle(home)
            r42Has(home,"A queued card changed or is no longer due. Finish this review and start a fresh one.")
            r42Absent(home,"R49 revised answer");r42Tap(home,"Finish review")
            r42Tap(home,"Review due in this deck");r42Has(home,"R49 revised question");r42Absent(home,"R49 revised answer")
            r42Tap(home,"Reveal answer");r42Has(home,"R49 revised answer");r42Tap(home,r42Prefix(home,"Good · "));r42Tap(home,"Done")
            r42PickDeck(home,"R42 review deck")
            val cardFile = File(context.cacheDir, "r42-cards.json").apply {
                writeText("""[{"front":"R42 imported front","back":"R42 imported back"}]""")
            }
            val before = r42Store().read().cards.size
            r42Import(home, "Import cards (JSON)", cardFile); r42DialogText("Validated 1 card. Preview")
            StudyVisualCapture.shot(home,"cards-import-preview")
            r42DialogAction(home, "Cancel")
            assertEquals(before, r42Store().read().cards.size)
            r42Import(home, "Import cards (JSON)", cardFile); r42DialogAction(home, "Confirm")
            assertEquals(before + 1, r42Store().read().cards.size)
            r42Tap(home, "Practice"); r42Tap(home, "Question bank")
            val qFile = File(context.cacheDir, "r42-questions.json").apply {
                writeText("""[{"topic":"R42 imported topic","type":"single","prompt":"R42 imported question","options":["A","B"],"correct":[0],"explain":"Why A"}]""")
            }
            val beforeQuestions = r42Store().read().questions.size
            r42Import(home, "Import questions (JSON)", qFile); r42DialogText("Validated 1 question. Preview")
            StudyVisualCapture.shot(home,"questions-import-preview")
            r42DialogAction(home, "Cancel")
            assertEquals(beforeQuestions, r42Store().read().questions.size)
            r42Import(home, "Import questions (JSON)", qFile); r42DialogAction(home, "Confirm")
            assertEquals(beforeQuestions + 1, r42Store().read().questions.size)
            assertTrue(r42Store().read().questions.any { (it.content as QuestionDraft).prompt == "R42 imported question" })
            r42Tap(home,"New question");r42DialogAction(home,"Multiple choice")
            r42Form(home,"R49 editor topic","R49 editor question","A\nB\nC","R49 explanation")
            r42DialogAction(home,"A");r42DialogAction(home,"C");r42DialogAction(home,"Confirm")
            r42DialogAction(home,"No source")
            val authored=r42Store().read().questions.single{(it.content as QuestionDraft).prompt=="R49 editor question"}
            assertEquals(setOf(0,2),(authored.content as QuestionDraft).correct)
            // Run the actual production remapping logic on API 27 as well as host.
            assertEquals(setOf(1,2),StudyR49Rules.retainedChoices(listOf("A","B","C"),setOf(0,2),listOf("B","C","A")))
            assertEquals(emptySet<Int>(),StudyR49Rules.retainedChoices(listOf("A","B"),setOf(0),listOf("A","A")))
        } finally {
            onUi { assertTrue(settings.edit().apply { if (old == null) remove("text_preset") else putString("text_preset", old) }
                .putBoolean("extra_large", oldExtra).commit()) }
            closeHome(home)
        }
    }

    @Test fun r42ActualPracticeExamPersistenceAndResults() {
        val topic = "R42 exercise topic"
        if (!StudyVisualCapture.enabled()) {
            r42SeedQuestions(topic, 2)
        } else {
            // The ledger orders by random record UUID. Assign distinct content in
            // persisted order only for these two fresh synthetic visual fixtures.
            r42SeedQuestions("R413 fixture staging", 2)
            val staged = r42Store().read().questions.filter {
                (it.content as QuestionDraft).topic == "R413 fixture staging"
            }
            check(staged.size == 2)
            r42Store().learning {
                staged.forEachIndexed { index, entry ->
                    question(QuestionDraft(topic, QuestionType.SINGLE, "$topic question ${index + 1}",
                        QuestionChoices(listOf("Correct option","Wrong option"), setOf(0)),
                        "$topic explanation ${index + 1}"), entry)
                }
            }
            val prompts = r42Store().read().questions.map { it.content as QuestionDraft }
                .filter { it.topic == topic }.map { it.prompt }
            check(prompts == listOf("$topic question 1", "$topic question 2"))
        }
        val previous = r42Store().read().attempts.size
        val previousExams = r42Store().read().examHeaders().size
        var home = openHome()
        try {
            r42Tap(home, "Practice"); r42Tap(home, "Quick practice"); r42DialogAction(home, topic); r42Form(home, "0")
            assertTrue(r42Store().read().pendingPractice().isEmpty())
            StudyVisualCapture.awaitTransientFeedback()
            // Out-of-range and malformed counts are distinct rejection paths.
            r42Tap(home, "Quick practice"); r42DialogAction(home, topic); r42Form(home, "not a number")
            assertTrue(r42Store().read().pendingPractice().isEmpty())
            assertEquals(previous,r42Store().read().attempts.size)
            r42Has(home,"Quick practice")
            StudyVisualCapture.awaitTransientFeedback()
            r42Tap(home, "Quick practice"); r42DialogAction(home, topic); r42Form(home, "1")
            r42Tap(home, "Wrong option"); r42Tap(home, "Save & leave"); r42DialogAction(home, "Cancel")
            r42Tap(home, "Save & leave"); r42DialogAction(home, "Confirm"); home = r42Resume(home)
            onUi { assertTrue(buttons(home.window.decorView).single { it.text.toString() == "Wrong option" }.isSelected) }
            r42Tap(home, "Check answer"); r42Has(home, "Incorrect"); r42Has(home, "Answer: Correct option")
            StudyVisualCapture.shot(home, "practice-checked-answer", expectedText = "Answer: Correct option")
            r42Tap(home, "Save practice result")
            assertTrue(r42Store().read().pendingPractice().isEmpty())
            assertEquals(previous + 1, r42Store().read().attempts.size)
            r42Navigate(home, "Results"); r42Has(home, "0 / 1 correct")
            r42Tap(home, "Review answers"); r42Has(home, "Your answer: Wrong option"); r42Has(home, "Correct answer: Correct option")
            StudyVisualCapture.shot(home, "practice-result-review")
            r42Tap(home, "Retry missed questions"); r42Tap(home, "Discard unfinished round"); r42DialogAction(home, "Confirm")
            assertTrue(r42Store().read().pendingPractice().isEmpty())
            val attemptsBeforeHistory=r42Store().read().attempts.size
            r42Tap(home, "Practice"); r42Tap(home,"Question bank")
            if("Practice history" in r42Labels(home)) r42Tap(home,"Practice history")
            r42Has(home,"Hide attempt history")
            r42Has(home,"0 / 1 correct")
            r42Tap(home,"Hide attempt history")
            r42Has(home,"Practice history")
            assertEquals(attemptsBeforeHistory,r42Store().read().attempts.size)
            r42Tap(home, "Practice"); r42Tap(home, "Exam setup and history"); r42Tap(home, "Start timed exam")
            r42DialogAction(home, topic); r42Form(home, "2", "0"); assertNull(r42Store().read().activeExam())
            StudyVisualCapture.awaitTransientFeedback()
            r42Tap(home, "Start timed exam"); r42DialogAction(home, topic)
            StudyVisualCapture.shot(home, "exam-setup-fields")
            r42Form(home, "2", "20")
            r42DialogAction(home, "0.5 points"); r42DialogText("incorrect −0.5")
            StudyVisualCapture.shot(home,"exam-rules")
            r42DialogAction(home, "Confirm")
            r42Has(home, "1 · Unanswered"); r42Tap(home, "Wrong option"); r42Has(home, "1 · Answered")
            r42Tap(home, "Flag question"); r42Has(home, "1 · Answered · flagged")
            StudyVisualCapture.shot(home, "exam-flagged")
            r42Tap(home, "Jump to question"); r42DialogAction(home, "2 · Unanswered"); r42Has(home, "Exam 2 / 2")
            r42Tap(home, "Correct option"); r42Tap(home, "Save & leave"); r42DialogAction(home, "Confirm"); home = r42Resume(home)
            r42Has(home, "Exam 2 / 2")
            onUi { assertTrue(buttons(home.window.decorView).single { it.text.toString() == "Correct option" }.isSelected) }
            r42Tap(home, "Submit exam"); r42DialogText("2 answered and 0 unanswered")
            StudyVisualCapture.shot(home,"exam-submit-confirm")
            r42DialogAction(home, "Confirm")
            assertNull(r42Store().read().activeExam())
            assertEquals(previousExams + 1, r42Store().read().examHeaders().size)
            val header = r42Store().read().examHeaders().last().content as ExamHeader
            assertEquals(2, header.rules.penalty); assertEquals(ExamEnd.SUBMITTED, header.end)
            r42Navigate(home, "Exams"); r42Has(home, "1/2 correct · 0.5 points")
            StudyVisualCapture.shot(home, "exam-results")
            r42Tap(home, "Review answers"); r42Has(home, "Your answer: Wrong option"); r42Has(home, "Correct answer: Correct option")
            r42Has(home, "$topic · 1/2 correct")
            StudyVisualCapture.shot(home, "exam-answer-review",expectedText="Back to exams")
            r42Tap(home, "Back to exams")
        } finally { closeHome(home) }
    }

    @Test fun r42ActualTutorPlannerAndDiagnostic() {
        val questionTopic = "R42 tutor questions"
        r42SeedQuestions(questionTopic, 1)
        r42SeedCard("R42 planner deck", "R42 planner due card")
        val question = r42Store().read().questions.single { (it.content as QuestionDraft).topic == questionTopic }
        r42Store().tutor {
            val subject = subject("R42 synthetic curriculum")
            val objective = TutorObjective(java.util.UUID.randomUUID(), "R42 review objective")
            // Visual QA adds a second subject with a sequence-zero linked topic later.
            // Give the lesson its own position so UUIDs cannot determine the captured order.
            val lessonSequence = if (StudyVisualCapture.enabled()) 1 else 0
            val ref = topic(TutorTopic(subject.id, "R42 learning topic", lessonSequence,
                TutorTopicLinks(emptyList(), listOf(objective), listOf(question.ref()))))
            lesson(TutorLesson(ref, listOf(TutorBlock(TutorBlockKind.EXPLANATION, objective.id, "R42 synthetic explanation"))))
        }
        var home = openHome()
        try {
            r42Tap(home, "Tutor"); r42Tap(home, "Learning preferences")
            StudyVisualCapture.shot(home, "tutor-preferences")
            r42Form(home, "R42 review daily", "English", "30", "")
            r42DialogAction(home, "Standard"); r42DialogAction(home, "Detailed"); r42DialogAction(home, "Beginner"); r42DialogAction(home, "Guided")
            val pref = r42Store().read().tutorEntries().single { it.content is TutorPreferences }.content as TutorPreferences
            assertEquals(TutorHints.GUIDED,pref.hints)
            r42Tap(home, "Daily learning plan"); r42Tap(home, "Preview plan"); r42Form(home, "30")
            val before = r42Labels(home).filter { it.matches(Regex("[1-9][0-9]*\\. .+")) }
            assertTrue("At least two genuine plan tasks", before.size >= 2)
            StudyVisualCapture.shot(home, "planner-preview", expectedText = before.first())
            r42Tap(home, "Move task 2 up")
            val after = r42Labels(home).filter { it.matches(Regex("[1-9][0-9]*\\. .+")) }
            assertEquals(before[1].substringAfter(". "), after[0].substringAfter(". "))
            assertEquals(before[0].substringAfter(". "), after[1].substringAfter(". "))
            r42Tap(home, "Accept this plan"); r42DialogAction(home, "Confirm")
            assertEquals(1, tutorPlans(r42Store().read()).size)
            r42Tap(home, "Today"); assertTrue(r42Labels(home).any { it.contains("tasks completed") })
            r42Has(home, "R42 review daily"); r42Has(home, "30 minutes per day")
            assertTrue(r42Labels(home).any { it.startsWith("Start 1: ") })
            r42Tap(home,"Edit study goal");r42DialogAction(home,"Cancel")
            StudyVisualCapture.shot(home, "today-goal-plan")
            r42Tap(home, "Tutor"); r42Has(home,"R42 learning topic · Lesson available")
            r42Tap(home,"Open topic: R42 learning topic");r42Has(home,"R42 learning topic")
            StudyVisualCapture.shot(home,"tutor-topic-detail",expectedText="Start lesson")
            r42Tap(home,"Back to Tutor");r42Tap(home, "Open curriculum"); r42Tap(home, "Start lesson"); r42Has(home, "R42 synthetic explanation")
            StudyVisualCapture.shot(home, "tutor-lesson")
            r42Tap(home, "Save & leave"); r42DialogAction(home, "Confirm"); home = r42Resume(home)
            r42Has(home, "R42 synthetic explanation")
            r42Tap(home, "Discard lesson progress"); r42DialogAction(home, "Confirm")
            r42Navigate(home, "Curriculum"); r42Tap(home, "Start diagnostic"); r42DialogText("1 mapped authored question?")
            StudyVisualCapture.shot(home,"diagnostic-setup")
            r42DialogAction(home,"Confirm")
            r42Has(home,"Diagnostic 1 / 1")
            StudyVisualCapture.shot(home,"diagnostic-active",expectedText="Submit diagnostic")
            r42Tap(home, "Correct option"); r42Tap(home, "Submit diagnostic"); r42DialogAction(home, "Confirm")
            r42Navigate(home,"Evidence"); r42Has(home, "R42 learning topic"); r42Has(home, "Understanding: 100%")
            StudyVisualCapture.awaitTransientFeedback()
            StudyVisualCapture.shot(home, "tutor-evidence")
            r42Navigate(home,"Diagnostic history"); r42Tap(home, "R42 learning topic · 1/1 correct")
            r42Has(home, "Your answer: Correct option"); r42Has(home, "Correct: Correct option")
            StudyVisualCapture.shot(home, "diagnostic-history")
            val retained=r42Store().read().entries.filterNot{it.content is TutorPreferences}.associate{it.id to it.revision}
            r42Tap(home,"Back to history");r42Tap(home,"Back to Tutor");r42Tap(home,"Reset learning preferences");r42DialogAction(home,"Cancel")
            assertTrue(r42Store().read().tutorEntries().any{it.content is TutorPreferences})
            r42Tap(home,"Reset learning preferences");r42DialogAction(home,"Confirm")
            assertFalse(r42Store().read().tutorEntries().any{it.content is TutorPreferences})
            assertEquals(retained,r42Store().read().entries.associate{it.id to it.revision})
        } finally { closeHome(home) }
    }

    @Test fun r44NativeNotebookControlsAndDurableBack() {
        checkIsolation()
        val notebook=StudyNotebookStore(Books.dir(context),File(StudyWorkspace.root(context),"study-notebook-meta"))
            .create(StudyNotebookStore.Record("R44 controls fixture",null,null),2)
        if (StudyVisualCapture.enabled()) {
            // BottomBarController reads the reader title separately from notebook metadata.
            check(StudyWorkspace.prefs(context, "study_titles").edit()
                .putString(notebook.name, "R44 controls fixture").commit())
        }
        val before=notebook.readBytes()
        val a=open(notebook)
        lateinit var originalInk:ByteArray
        try {
            val checks=StudyDevicePaletteChecks(a)
            checks.exercise()
            val originalTools=checks.measure().getJSONArray("tools").toString()
            originalInk=checks.seedFixtureInk()
            checks.openMenu()
            StudyVisualCapture.shot(a,"reader-controls",requiredDescriptions=setOf("Save & back","Contents","Search"),liveFacts={checks.menuFacts()})
            checks.closeMenu()
            repeat(3) {
                checks.openMenu()
                checks.closeMenu()
                assertEquals("Palette geometry changed after Reader controls",originalTools,checks.measure().getJSONArray("tools").toString())
                checks.assertFixtureInk(originalInk)
            }
            checks.saveAndBack()
        } finally { if(!a.isDestroyed)close(a) }
        val reopened=open(notebook)
        try { StudyDevicePaletteChecks(reopened).assertFixtureInk(originalInk) } finally { close(reopened) }
        assertArrayEquals(before,notebook.readBytes())
        assertEquals("R44 controls fixture", StudyNotebookStore(Books.dir(context),File(StudyWorkspace.root(context),"study-notebook-meta")).read(notebook.name)?.title)
    }

    @Test fun r44ReaderControlsPdfEpub() {
        for((fileName,frame,mode) in listOf(Triple("outline.pdf","pdf-reader-controls","Zoom +"),Triple("sample.epub","epub-reader-controls","Text +"))) {
            val file=fixture(fileName)
            val before=file.readBytes()
            val a=open(file)
            try {
                val checks=StudyDevicePaletteChecks(a)
                checks.openMenu(mode)
                val menuLabels=activeNodes()
                try {
                    assertTrue("Actual page jump control missing",menuLabels.any { it.text?.toString()=="Jump to page" && it.isVisibleToUser && it.isEnabled && it.isClickable })
                    assertTrue("Actual previous page missing",menuLabels.any { it.text?.toString()=="Previous page" && it.isVisibleToUser })
                    assertTrue("Actual next page missing",menuLabels.any { it.text?.toString()=="Next page" && it.isVisibleToUser })
                } finally {menuLabels.forEach {it.recycle()}}
                StudyVisualCapture.shot(a,frame,requiredDescriptions=setOf("Save & back","Contents","Search",mode),liveFacts={checks.menuFacts()})
                checks.closeMenu()
                checks.openMenu(mode)
                if(fileName=="outline.pdf") {
                    val originalPage=field(a,"currentPage") as Int
                    val total=field(a,"pageCount") as Int
                    assertTrue("Expected multipage PDF fixture",total>1)
                    fun choosePageControl(label:String) {
                        val nodes=activeNodes()
                        try {
                            val target=nodes.single { it.text?.toString()?.equals(label,ignoreCase=true)==true && it.isVisibleToUser && it.isEnabled && it.isClickable }
                            assertTrue("Actual page action rejected: $label",target.performAction(AccessibilityNodeInfo.ACTION_CLICK))
                        } finally {nodes.forEach {it.recycle()}}
                    }
                    val originalZoom=currentTarget(a).zoom
                    checks.stepPdfZoom(true)
                    until("Zoom + must magnify the fixed page") { currentTarget(a).zoom > originalZoom }
                    checks.stepPdfZoom(false)
                    until("Zoom − must restore the starting scale") { kotlin.math.abs(currentTarget(a).zoom-originalZoom)<0.001f }
                    assertEquals(originalPage,field(a,"currentPage") as Int)
                    val forward=originalPage+1<total
                    val next=if(forward)originalPage+1 else originalPage-1
                    choosePageControl(if(forward)"Next page" else "Previous page")
                    until("Actual page control did not navigate"){field(a,"currentPage")==next}
                    checks.openMenu(mode)
                    choosePageControl(if(forward)"Previous page" else "Next page")
                    until("Actual reverse page control did not restore page"){field(a,"currentPage")==originalPage}
                    checks.openMenu(mode)
                    choosePageControl("Jump to page")
                    until("Actual page entry dialog missing"){
                        val nodes=activeNodes()
                        try {nodes.any {it.text?.toString()=="Go to page" && it.isVisibleToUser}} finally {nodes.forEach{it.recycle()}}
                    }
                    choosePageControl("Cancel")
                    checks.openMenu(mode)
                    assertEquals(originalPage,field(a,"currentPage") as Int)
                    fun submitJump(destination: Int) {
                        choosePageControl("Jump to page")
                        val value = (destination + 1).toString()
                        val args = Bundle().apply {
                            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, value)
                        }
                        val nodes = waitForNodes("Page number entry") { rows ->
                            rows.any { it.isEditable && it.isEnabled && it.isVisibleToUser && it.contentDescription?.toString()=="Page number" }
                        }
                        try {
                            val input=nodes.single { it.isEditable && it.contentDescription?.toString()=="Page number" }
                            assertTrue("Page number was rejected",input.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT,args))
                        } finally { nodes.forEach { it.recycle() } }
                        until("Page number did not settle") {
                            val rows=activeNodes()
                            try { rows.any { it.isEditable && it.text?.toString()==value } }
                            finally { rows.forEach { it.recycle() } }
                        }
                        choosePageControl("Go")
                        until("One-based page entry did not reach the native destination") {
                            field(a,"currentPage")==destination && native(a) { handle -> NativeBridge.nativeCurrentPage(handle) }==destination
                        }
                        checks.openMenu(mode)
                    }
                    submitJump(next)
                    submitJump(originalPage)
                }
                checks.saveFromMenu()
            } finally { if(!a.isDestroyed)close(a) }
            assertArrayEquals("Original publication bytes changed",before,file.readBytes())
            StudyFiles.verifyEdition(file)
        }
    }

    @Test fun r42ActualMultiPageCardSourceHandoff() {
        val file = fixture("outline.pdf")
        val initial = open(file)
        val segments = try { listOf(segment(initial, 0), segment(initial,1)) } finally { close(initial) }
        val locator = PageExcerptLocator.encode(segments, true)
        r42SeedCard("R42 multipage deck", "R42 multipage card", ReaderSourceAnchor.Pdf(
            org.vaachak.study.core.ReaderEdition("local", file.name, file.nameWithoutExtension),0,true,locator))
        val home = openHome()
        try {
            r42Tap(home,"Practice"); r42Tap(home,"Decks and flashcards"); r42PickDeck(home,"R42 multipage deck")
            r42Tap(home,"Open 2 selected excerpts")
            r42Reader(home,file,{ r42DialogAction(home,"Open all captured PDF pages") }) {
                assertEquals(0,field(it,"currentPage")); assertTrue(overlay(it,0)); noInk(it)
                jump(it,1); assertTrue(overlay(it,1)); noInk(it)
            }
        } finally { closeHome(home) }
        StudyFiles.verifyEdition(file)
    }

    @Test fun r410ActualSelectionHandoffs() {
        val pdf = fixture("outline.pdf")
        val epub = fixture("sample.epub")
        val original = pdf.readBytes()
        val home = openHome()
        try {
            val reader = openFromHome(home,pdf)
            val selected = try {
                val segment = chooseWholePdfPage(reader,0,"Add note")
                until("Selection notebook handoff closed reader") { reader.isDestroyed }
                assertTrue(engine(reader).awaitTermination(90,TimeUnit.SECONDS))
                segment
            } finally { close(reader) }
            until("Home received note selection") { var ready=false; onUi { ready=home.readerExcerpt != null }; ready };r42Settle(home);r42Has(home,"Note from reader selection")
            StudyVisualCapture.shot(home,"note-from-selection",expectedText="Create linked notebook from selection")
            val before=Books.list(context).map{it.name}.toSet()
            r42Tap(home,"Create linked notebook from selection");r42Form(home,"R410 native note","2")
            r42DialogAction(home,"Cancel")
            assertEquals(before,Books.list(context).map{it.name}.toSet())
            r42Tap(home,"Create linked notebook from selection");r42Form(home,"R410 native note","2")
            r42DialogAction(home,"Confirm")
            val added=Books.list(context).single{it.name !in before}
            val record=StudyNotebookStore(Books.dir(context),File(StudyWorkspace.root(context),"study-notebook-meta")).read(added.name)!!
            assertEquals(pdf.name,record.sourceId);assertEquals(selected.locator,record.target)
            assertArrayEquals(original,pdf.readBytes())
            val learner = openFromHome(home,epub)
            try {
                chooseWholeEpubPage(learner,0,"Ask offline Tutor")
                until("Selection Tutor handoff closed reader") { learner.isDestroyed }
                assertTrue(engine(learner).awaitTermination(90,TimeUnit.SECONDS))
            } finally { close(learner) }
            until("Home received Tutor selection") { var ready=false; onUi { ready=home.readerExcerpt != null }; ready };r42Settle(home);r42Has(home,"Study the selected passage")
            r42Has(home,"No authored topic is linked to this edition. Open curriculum to author one.")
            StudyVisualCapture.shot(home,"tutor-from-selection",expectedText="Discard reader excerpt")
            val source = requireNotNull(home.readerExcerpt).source
            r42Tap(home,"Discard reader excerpt")
            r42Absent(home,"Study the selected passage")
            r42Store().tutor {
                val subject = subject("R410 native tutor")
                topic(TutorTopic(subject.id,"R410 linked passage",0,
                    TutorTopicLinks(emptyList(),listOf(TutorObjective(java.util.UUID.randomUUID(),"Read passage")),emptyList()),source))
            }
            onUi { home.refresh() };r42Settle(home)
            val linkedReader = openFromHome(home,epub)
            try { chooseWholeEpubPage(linkedReader,0,"Ask offline Tutor");until("Linked Tutor reader closed"){linkedReader.isDestroyed} }
            finally { close(linkedReader) }
            r42Settle(home)
            StudyVisualCapture.shot(home,"tutor-populated",expectedText="Browse learning path")
            if (StudyVisualCapture.enabled()) {
                assertEquals(
                    "Expected the linked passage before the authored lesson",
                    listOf("Open topic: R410 linked passage", "Open topic: R42 learning topic"),
                    r42Labels(home).filter { it.startsWith("Open topic: ") }
                )
            }
            r42Tap(home,"Study: R410 linked passage");r42Has(home,"R410 linked passage")
            onUi { home.redraw() };r42Settle(home);r42Tap(home,"Discard reader excerpt")
            val noteReader = openFromHome(home,epub)
            try { chooseWholeEpubPage(noteReader,0,"Add note");until("EPUB note reader closed"){noteReader.isDestroyed} }
            finally { close(noteReader) }
            r42Settle(home);r42Tap(home,"Create linked notebook from selection");r42Form(home,"R410 EPUB note","1");r42DialogAction(home,"Confirm")
            val epubRecord = Books.list(context).filter{it.name.startsWith("notebook-")}.mapNotNull {
                StudyNotebookStore(Books.dir(context),File(StudyWorkspace.root(context),"study-notebook-meta")).read(it.name)
            }.single { it.title == "R410 EPUB note" }
            assertEquals(epub.name,epubRecord.sourceId);assertTrue(epubRecord.target!!.startsWith("range:"))
            r42Tap(home,"Settings");r42Tap(home,"Library & storage");r42Has(home,"Browse library");StudyVisualCapture.shot(home,"settings-library-storage",expectedText="Browse library")
            r42Tap(home,"Recovery options")
            r42Tap(home,"Reading");r42Has(home,"Reader and handwriting settings");StudyVisualCapture.shot(home,"settings-reading",expectedText="Reader and handwriting settings")
            r42Tap(home,"Tutor & Practice");StudyVisualCapture.shot(home,"settings-tutor-practice",expectedText="Learning preferences");r42Tap(home,"Learning preferences");r42DialogAction(home,"Cancel")
            r42Tap(home,"Tutor");r42Tap(home,"Guided lesson")
            r42Tap(home,"Tutor");r42Tap(home,"Revision")
            r42Tap(home,"Tutor");r42Tap(home,"Problem solving");r42DialogAction(home,"Cancel")
        } finally { closeHome(home) }
        StudyFiles.verifyEdition(pdf);StudyFiles.verifyEdition(epub)
    }

    @Test fun r411ActualTextNotesAndNativeHighlights() {
        // Unique synthetic edition, distinct from all no-ink regression fixtures.
        val bytes = instrumentation.context.assets.open("outline.pdf").use { it.readBytes() } +
            "\n% R411 isolated annotation fixture\n".toByteArray(Charsets.US_ASCII)
        val pdf = StudyFiles.admit(Books.dir(context), bytes.inputStream())
        val home = openHome()
        try {
            val reader = openFromHome(home,pdf)
            val selection = try {
                val chosen=chooseWholePdfPage(reader,0,"Add note")
                until("R411 text note handoff"){reader.isDestroyed}
                chosen
            } finally { close(reader) }
            r42Settle(home)
            r42Tap(home,"Create typed note from selection")
            StudyVisualCapture.shot(home,"text-note-editor")
            r42DialogAction(home,"Cancel")
            assertTrue(r42Store().read().readingAnnotations.none{(it.content as ReadingAnnotation).source?.edition?.documentId==pdf.name})
            r42Tap(home,"Create typed note from selection");r42Form(home,"R411 excerpt note","Synthetic private note")
            r42Has(home,"R411 excerpt note")
            val note=r42Store().read().readingAnnotations.single{(it.content as ReadingAnnotation).title=="R411 excerpt note"}
            assertEquals(selection.text,(note.content as ReadingAnnotation).excerpt)
            assertEquals(selection.locator,((note.content as ReadingAnnotation).source as ReaderSourceAnchor.Pdf).glyphRange)
            r42Tap(home,"Edit text note");r42Form(home,"R411 excerpt note","Revised private note")
            assertEquals(2L,r42Store().read().readingAnnotations.single{it.id==note.id}.revision)
            StudyVisualCapture.shot(home,"text-note-register",expectedText="Edit text note")
            r42Reader(home,pdf,{r42Tap(home,"Return to selected text")}) { restored ->
                assertTrue(overlay(restored,0));noInk(restored)
            }
            r42Settle(home)
            val highlightReader=openFromHome(home,pdf)
            try {
                chooseWholePdfPage(highlightReader,0,"Highlight")
                native(highlightReader){ handle ->
                    assertTrue(WireCodec.decodeStrokes(NativeBridge.nativeInkStrokesForDraw(handle,0)).isNotEmpty())
                }
                val saved=r42Store().read().readingAnnotations.single{(it.content as ReadingAnnotation).kind==ReadingAnnotation.Kind.HIGHLIGHT && (it.content as ReadingAnnotation).source?.edition?.documentId==pdf.name}
                assertEquals(selection.text,(saved.content as ReadingAnnotation).excerpt)
                chooseWholePdfPage(highlightReader,0,"Highlight")
                assertEquals(1,r42Store().read().readingAnnotations.count{
                    (it.content as ReadingAnnotation).kind==ReadingAnnotation.Kind.HIGHLIGHT &&
                        (it.content as ReadingAnnotation).source?.edition?.documentId==pdf.name
                })
            } finally { close(highlightReader) }
            r42Settle(home)
            r42Tap(home,"Notes");r42Tap(home,"Text notes and highlights")
            StudyVisualCapture.shot(home,"highlight-register",expectedText="Remove passage from register")
            r42Tap(home,"Type: All");r42DialogAction(home,"Text notes");r42Has(home,"R411 excerpt note");r42Absent(home,"Remove passage from register")
            StudyVisualCapture.shot(home,"register-type-notes",expectedText="Type: Text notes")
            r42Tap(home,"Type: Text notes");r42DialogAction(home,"Highlighted passages");r42Absent(home,"R411 excerpt note");r42Has(home,"Remove passage from register")
            StudyVisualCapture.shot(home,"register-type-highlights",expectedText="Type: Highlighted passages")
            r42Tap(home,"Search text notes and highlights");r42Form(home,"R412 no matching excerpt")
            r42Has(home,"No matching text notes or highlighted passages.")
            StudyVisualCapture.shot(home,"register-no-match",expectedText="Clear search")
            r42Tap(home,"Clear search");r42Tap(home,"Export protected learning backup");r42DialogAction(home,"Cancel")
            r42Tap(home,"Type: Highlighted passages");r42DialogAction(home,"All")
            r42Tap(home,"Remove passage from register");r42DialogAction(home,"Confirm")
            assertTrue(r42Store().read().readingAnnotations.none{(it.content as ReadingAnnotation).kind==ReadingAnnotation.Kind.HIGHLIGHT && (it.content as ReadingAnnotation).source?.edition?.documentId==pdf.name})
            val reopened=openFromHome(home,pdf)
            try {
                jump(reopened,0)
                native(reopened){handle -> assertTrue(WireCodec.decodeStrokes(NativeBridge.nativeInkStrokesForDraw(handle,0)).isNotEmpty())}
            } finally { close(reopened) }
            assertArrayEquals(bytes,pdf.readBytes())
            val epub=fixture("sample.epub")
            val epubReader=openFromHome(home,epub)
            try {
                chooseWholeEpubPage(epubReader,0,"Add note")
                until("R411 EPUB text note handoff"){epubReader.isDestroyed}
            } finally {close(epubReader)}
            r42Settle(home);r42Tap(home,"Create typed note from selection")
            r42Form(home,"R411 EPUB text note","EPUB note body")
            val savedEpub=r42Store().read().readingAnnotations.single{(it.content as ReadingAnnotation).title=="R411 EPUB text note"}
            val anchor=(savedEpub.content as ReadingAnnotation).source as ReaderSourceAnchor.Epub
            assertEquals(epub.name,anchor.edition.documentId);assertTrue(anchor.locator.startsWith("range:"))
            StudyVisualCapture.shot(home,"epub-text-note-register",expectedText="Return to selection start")
            r42Reader(home,epub,{r42Tap(home,"Return to selection start")}) { restored -> assertEquals(epub.name,restored.intent.getStringExtra(ReaderActivity.EXTRA_BOOK_ID)) }
            StudyFiles.verifyEdition(epub)
        } finally { closeHome(home) }
        StudyFiles.verifyEdition(pdf)
    }

}
