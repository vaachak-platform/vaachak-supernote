package dev.jraghavan.inkread

import android.app.Activity
import android.app.AlertDialog
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.MotionEvent
import android.widget.Toast
import kotlin.math.max
import kotlin.math.min

/**
 * Lasso selection + Define-tool text selection (ADR-INKREAD-0010), extracted from
 * `ReaderActivity` (SRP). Owns the selection state (stroke ids + normalized bounds), the lasso
 * loop capture/finalize (ink OR printed-text fallback), selection move, the selection-toolbar
 * actions (delete/cut/copy/paste/select-all/digest/done), ink undo/redo, and the Define tool's tap-vs-drag
 * dispatch. The shell keeps the selection toolbar view, the page/zoom geometry,
 * and the draw primitives — all reached through [Host].
 *
 * Threading mirrors the original inline code: capture runs on the UI thread; the core calls run
 * on the engine thread via [Host.engineExecute]. [selectionBounds]/[selectedIds] stay volatile —
 * written on the engine thread, read by the UI render path.
 */
internal class LassoController(private val host: Host) {

    /** What the lasso needs from the reader shell. */
    interface Host {
        /** Context for dialogs/toasts/clipboard, `runOnUiThread`. */
        val activity: Activity

        /** The open document handle (`0` = none); read live per call. */
        val docHandle: Long

        val currentPage: Int

        fun selectionTarget(): StudySelectionTarget

        fun sendExcerpt(target: StudySelectionTarget, text: String, range: String?)
        fun pageExcerpt(target: StudySelectionTarget, text: String, range: String?, finish: Boolean)
        fun registerHighlight(target: StudySelectionTarget, text: String, range: String?)
        fun clearPageExcerpt()
        fun sendExcerptFor(target: StudySelectionTarget, text: String, range: String?, destination: StudyR410Routes.Destination)
        fun continuousPdf(target: StudySelectionTarget, range: String, step: StudyContinuousPdfDraft.Step)
        fun continuousEpub(target: StudySelectionTarget, range: String, text: String, step: StudyContinuousPdfDraft.Step)

        /** View geometry (the zoom/pan model stays in the shell). */
        val viewW: Int

        val viewH: Int

        val zoom: Float

        val surfaceW: Int

        val surfaceH: Int

        /** The active annotation tool (for the hint + empty-selection toast). */
        val activeTool: Tool

        /** Current highlighter swatch (packed r<<24|g<<16|b<<8|a). */
        val highlightColor: Int

        // View↔normalized transforms (shell owns zoom/pan).
        fun vToNx(vx: Float): Float

        fun vToNy(vy: Float): Float

        fun nToVx(nx: Float): Float

        fun nToVy(ny: Float): Float

        /** Run [block] on the single engine thread (serializes native access). */
        fun engineExecute(block: () -> Unit)

        /** Draw an in-progress gesture path over the cached page (UI thread). */
        fun drawLivePath(buf: ArrayList<Float>, paint: Paint)

        /** Blit the cached page with [draw] painted over it; no-op without a cached page. */
        fun overlayOnPage(draw: (android.graphics.Canvas) -> Unit)

        /** Re-render the core page into the panel (engine thread). */
        fun renderAndBlit()

        /** Re-render + refresh (any thread). */
        fun repaintPanel()

        /** Force a panel refresh of what's already blitted (engine thread). */
        fun refreshPanel()

        /** Wipe the firmware ink overlay (engine thread). */
        fun clearFirmwareInk()

        /** (Re)arm the trailing-edge deferred ink autosave. */
        fun scheduleInkFlush()

        /** Show/anchor the floating selection toolbar (UI thread). */
        fun showSelectionToolbar(rect: RectF, canPaste: Boolean)

        fun dismissSelectionToolbar()

        // Sibling-controller actions offered from the text-selection sheet.
        /** Engine thread: word lookup at a normalized point (Define tap). */
        fun defineWord(page: Int, nx: Float, ny: Float)

        fun defineSelectionText(text: String)

        fun addDigest(page: Int, boundsNorm: FloatArray)

        fun addDigestText(page: Int, text: String, boundsNorm: FloatArray?)

        /** Verbose diagnostic log, gated by the shell's `DIAG` flag. */
        fun diag(msg: () -> String)
    }

    private val activity: Activity get() = host.activity
    private fun runOnUiThread(block: () -> Unit) = activity.runOnUiThread(block)
    private val mainHandler = Handler(Looper.getMainLooper())

    /** In-progress lasso loop as interleaved view-px x,y; UI-thread only. */
    private val lassoBuf = ArrayList<Float>()

    /** Net for a swallowed stylus UP during the lasso loop. */
    private val lassoFinalize = Runnable { finalizeLasso() }

    /** 0=Smart, 1=Freehand lasso (NeoReader's two modes). */
    @Volatile private var lassoMode = 0

    /** The current selection's stroke ids (empty = no selection); read on both threads. */
    @Volatile private var selectedIds = IntArray(0)

    /** The selection's normalized bounds [x0,y0,x1,y1] for the box + toolbar anchor; empty = none. */
    @Volatile var selectionBounds = FloatArray(0)
        private set

    /** When dragging the selection to move it: the down point (view px) and whether a move began. */
    private var moveStartX = 0f
    private var moveStartY = 0f
    private var movingSelection = false

    /** In-progress selection stroke as interleaved view-px x,y; UI-thread only. */
    private val selBuf = ArrayList<Float>()
    private var gestureTarget: StudySelectionTarget? = null
    @Volatile private var inkTarget: StudySelectionTarget? = null
    private val selectionEpoch = java.util.concurrent.atomic.AtomicLong()
    private var textDialog: AlertDialog? = null

    private fun target() = host.selectionTarget().copy(epoch = selectionEpoch.get())
    internal fun valid(captured: StudySelectionTarget?) = captured?.matches(target()) == true
    private fun validOnEngine(captured: StudySelectionTarget?): Boolean = captured != null && valid(captured) &&
        runCatching { NativeBridge.nativeCurrentPage(captured.handle) == captured.page }.getOrDefault(false)

    /** Invalidate callbacks immediately; clear UI gesture buffers on the main thread. */
    fun invalidate() {
        selectionEpoch.incrementAndGet()
        inkTarget = null
        selectedIds = IntArray(0)
        selectionBounds = FloatArray(0)
        runOnUiThread {
            mainHandler.removeCallbacks(lassoFinalize)
            mainHandler.removeCallbacks(selectionFinalize)
            gestureTarget = null
            lassoBuf.clear(); selBuf.clear(); movingSelection = false
            textDialog?.dismiss(); textDialog = null
            host.dismissSelectionToolbar()
        }
    }

    /** Net for a swallowed stylus UP during selection (mirrors the pen path's strokeFinalize). */
    private val selectionFinalize = Runnable { finalizeSelection() }

    /** Dashed marching-ants line for the in-progress lasso loop (mirrors the firmware's own
     *  AreaSelectionView dashPaint — DashPathEffect{6,6} on a normal canvas). */
    private val lassoPaint = Paint().apply {
        color = Color.BLACK
        style = Paint.Style.STROKE
        strokeWidth = 2f
        isAntiAlias = true
        pathEffect = android.graphics.DashPathEffect(floatArrayOf(8f, 6f), 0f)
    }

    val hasSelection: Boolean get() = selectedIds.isNotEmpty() && valid(inkTarget)

    /** Toggle Smart ↔ Freehand; returns the new mode's display name (for the toast). */
    fun cycleLassoMode(): String {
        lassoMode = if (lassoMode == 0) 1 else 0
        return if (lassoMode == 0) "Smart lasso" else "Freehand lasso"
    }

    /** Drop any lasso selection when the page changes — the ids belong to the old page (engine). */
    fun dropSelectionForPageChange() {
        invalidate()
    }

    /** A tool switch ends any lasso selection (it's page- and tool-specific); no repaint here —
     *  the switch itself repaints. */
    fun dropSelectionForToolChange() {
        invalidate()
    }

    /** Forget the selection on document close (ink is persisted by the core to its sidecar). */
    fun reset() = invalidate()

    // ===== Lasso selection (ADR-INKREAD-0010) =====

    /**
     * Capture the lasso stylus gesture. If the down lands **inside** an active selection, the gesture
     * MOVES that selection (NeoReader: drag the selection); otherwise it draws a new lasso loop.
     */
    fun captureLasso(e: MotionEvent) {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                if (valid(inkTarget) && selectedIds.isNotEmpty() && pointInSelection(e.x, e.y)) {
                    gestureTarget = target()
                    movingSelection = true
                    moveStartX = e.x; moveStartY = e.y
                } else {
                    invalidate()
                    gestureTarget = target()
                    movingSelection = false
                    lassoBuf.clear()
                    lassoBuf.add(e.x); lassoBuf.add(e.y)
                    armLassoTimeout()
                }
            }
            MotionEvent.ACTION_MOVE -> {
                if (!valid(gestureTarget)) return
                if (movingSelection) return // the move is applied once, on UP (one e-ink refresh)
                for (i in 0 until e.historySize) {
                    lassoBuf.add(e.getHistoricalX(i)); lassoBuf.add(e.getHistoricalY(i))
                }
                lassoBuf.add(e.x); lassoBuf.add(e.y)
                armLassoTimeout()
                // We own the loop pixels (firmware EMR ink suppressed): dashed marching-ants line.
                host.drawLivePath(lassoBuf, lassoPaint)
            }
            MotionEvent.ACTION_CANCEL -> { invalidate(); host.engineExecute { host.clearFirmwareInk(); host.repaintPanel() } }
            MotionEvent.ACTION_UP -> {
                if (!valid(gestureTarget)) return
                if (movingSelection) {
                    movingSelection = false
                    gestureTarget = null
                    applySelectionMove(e.x - moveStartX, e.y - moveStartY)
                } else {
                    lassoBuf.add(e.x); lassoBuf.add(e.y)
                    mainHandler.removeCallbacks(lassoFinalize)
                    finalizeLasso()
                }
            }
        }
    }

    private fun armLassoTimeout() {
        mainHandler.removeCallbacks(lassoFinalize)
        mainHandler.postDelayed(lassoFinalize, ReaderActivity.STROKE_PAUSE_MS)
    }

    /** Whether a view-px point falls inside the current selection's bounds. */
    private fun pointInSelection(x: Float, y: Float): Boolean {
        val b = selectionBounds
        if (b.size != 4 || host.viewW == 0 || host.viewH == 0) return false
        val nx = host.vToNx(x); val ny = host.vToNy(y)
        return nx in b[0]..b[2] && ny in b[1]..b[3]
    }

    /** Close the loop and ask the core which strokes it selects (engine thread). */
    private fun finalizeLasso() {
        host.diag { "DIAG finalizeLasso buf=${lassoBuf.size / 2} pts mode=$lassoMode" }
        if (lassoBuf.size < 6) { // need ≥3 points for a polygon
            lassoBuf.clear()
            host.engineExecute { host.clearFirmwareInk(); host.repaintPanel() }
            return
        }
        val captured = gestureTarget
        gestureTarget = null
        if (captured == null || !valid(captured)) { lassoBuf.clear(); return }
        val raw = lassoBuf.toFloatArray()
        lassoBuf.clear()
        val w = host.viewW; val h = host.viewH
        if (w == 0 || h == 0) return
        val poly = FloatArray(raw.size)
        var i = 0
        while (i + 1 < raw.size) {
            poly[i] = host.vToNx(raw[i])
            poly[i + 1] = host.vToNy(raw[i + 1])
            i += 2
        }
        host.engineExecute {
            if (!validOnEngine(captured)) return@engineExecute
            val ids = try {
                NativeBridge.nativeInkSelectInPolygon(host.docHandle, poly, lassoMode)
            } catch (e: RuntimeException) {
                return@engineExecute
            }
            host.diag { "DIAG lasso selected ${ids.size} strokes from ${poly.size / 2}-pt loop" }
            // No ink under the loop → fall back to selecting the PRINTED words inside it (the user
            // circled book text, not handwriting). Lasso thus selects ink OR text — circle anything.
            if (!validOnEngine(captured)) return@engineExecute
            if (ids.isEmpty()) selectTextInLoop(poly, captured) else setSelection(ids, captured)
        }
    }

    /**
     * Lasso text fallback (engine thread): the gesture found no ink, so select printed text. An
     * **open diagonal drag** across lines (start far from lift, spanning >1 line) is a reading-order
     * line span — start line through the line before the lift taken whole, the lift line clipped to
     * its word, gaps filled ([NativeBridge.nativeTextLineSpan]). A **closed loop** around a few words
     * uses the polygon's bounding box ([NativeBridge.nativeTextInRect]). Then offer the actions.
     */
    private fun selectTextInLoop(poly: FloatArray, captured: StudySelectionTarget) {
        if (host.docHandle == 0L || poly.size < 6) {
            runOnUiThread { Toast.makeText(activity, "Nothing under the loop", Toast.LENGTH_SHORT).show() }
            return
        }
        val sx = poly[0]; val sy = poly[1]
        val ex = poly[poly.size - 2]; val ey = poly[poly.size - 1]
        var x0 = Float.MAX_VALUE; var y0 = Float.MAX_VALUE; var x1 = -Float.MAX_VALUE; var y1 = -Float.MAX_VALUE
        var i = 0
        while (i + 1 < poly.size) {
            x0 = minOf(x0, poly[i]); x1 = maxOf(x1, poly[i])
            y0 = minOf(y0, poly[i + 1]); y1 = maxOf(y1, poly[i + 1])
            i += 2
        }
        // A MULTI-LINE text selection always reads in reading order — intermediate lines whole, the
        // last line clipped — whether the gesture was an open drag or a closed loop (a geometric
        // bbox across lines would catch only the columns inside the loop, leaving intermediate lines
        // partial). Use the drag's start→lift when it's a directional open drag; for a closed loop
        // use its top-left→bottom-right corners so the span still reads top to bottom.
        val openDrag = kotlin.math.hypot(ex - sx, ey - sy) > OPEN_DRAG_FRAC
        val multiLine = (y1 - y0) > MULTILINE_DRAG_FRAC
        if (multiLine) {
            if (openDrag) presentLineSpanSelection(captured, sx, sy, ex, ey, "No text under the selection")
            // Closed loop: corner→corner. The last line is clipped to the loop's rightmost extent
            // (x1), an approximation — for an irregular loop that may run a word or two past where the
            // user closed it on the bottom line. Acceptable for circling a region; the directional
            // open-drag path above clips precisely to the actual lift point.
            else presentLineSpanSelection(captured, x0, y0, x1, y1, "No text under the selection")
        } else {
            // Single line → the dragged/circled span on that line (precise, horizontal).
            presentTextSelection(captured, x0, y0, x1, y1, "Nothing under the loop — circle ink or printed words")
        }
    }

    /**
     * Select the printed text in a normalized rect, shade the caught boxes, and offer
     * Define / Copy / Highlight (engine thread). Shared by the lasso text fallback and a Define-tool
     * drag. [emptyMsg] is toasted when the rect holds no text. A drag is a *selection*, never an
     * auto-lookup — the user picks Define from the action sheet if they want a definition.
     */
    private fun presentTextSelection(captured: StudySelectionTarget, x0: Float, y0: Float, x1: Float, y1: Float, emptyMsg: String) {
        if (!validOnEngine(captured)) return
        val sel = try {
            WireCodec.decodeSelection(NativeBridge.nativeTextInRect(host.docHandle, host.currentPage, x0, y0, x1, y1))
        } catch (e: RuntimeException) {
            Selection("", emptyList())
        }
        // A rectangle and a line-span query have different selected glyph sets. Never derive
        // a line-span locator from its bounding rectangle or gap-filled highlight boxes.
        val range = if (sel.boxes.size == 1 && !sel.isEmpty && valid(captured) && captured.zoom <= 1.001f) {
            runCatching { NativeBridge.nativeSelectionPins(captured.handle, captured.page, x0, y0, x1, y1) }
                .getOrNull()?.takeIf { it.isNotEmpty() && it.toByteArray(Charsets.UTF_8).size <= 8180 }
                ?.let { "range:$it" }
        } else null
        showSelectionResult(sel, emptyMsg, captured, range ?: fixedRange(captured, sel, x0, y0, x1, y1, false))
    }

    /**
     * Multi-line drag (engine thread): the reading-order selection the core sweeps from the drag's
     * start point to its lift point — whole lines through to the line before the lift, the lift line
     * clipped to the word under it, inter-line gaps filled (see [NativeBridge.nativeTextLineSpan]).
     */
    private fun presentLineSpanSelection(captured: StudySelectionTarget, sx: Float, sy: Float, ex: Float, ey: Float, emptyMsg: String) {
        if (!validOnEngine(captured)) return
        host.diag { "DIAG lineSpan start=(%.3f,%.3f) lift=(%.3f,%.3f) page=${host.currentPage}".format(sx, sy, ex, ey) }
        val sel = try {
            WireCodec.decodeSelection(NativeBridge.nativeTextLineSpan(host.docHandle, host.currentPage, sx, sy, ex, ey))
        } catch (e: RuntimeException) {
            Selection("", emptyList())
        }
        val range = if (!sel.isEmpty && valid(captured) && captured.zoom <= 1.001f) {
            runCatching { NativeBridge.nativeLineSpanPins(captured.handle, captured.page, sx, sy, ex, ey) }
                .getOrNull()?.takeIf { it.isNotEmpty() && it.toByteArray(Charsets.UTF_8).size <= 8180 }
                ?.let { "range:$it" }
        } else null
        showSelectionResult(sel, emptyMsg, captured, range ?: fixedRange(captured, sel, sx, sy, ex, ey, true))
    }

    private fun fixedRange(captured: StudySelectionTarget, sel: Selection, x0: Float, y0: Float, x1: Float, y1: Float, lineSpan: Boolean): String? {
        if (sel.isEmpty || !valid(captured) || captured.zoom > 1.001f) return null
        return runCatching {
            NativeBridge.nativeStudyFixedRange(captured.handle, captured.page, x0, y0, x1, y1, lineSpan)
                .takeIf { it.startsWith("pdf-glyph-v1:") && it.split(':', limit = 5).last() == sel.text.trim() }
        }.getOrNull()
    }

    /** Render the caught selection's boxes and offer the action sheet — shared by the bbox and
     *  line-span selection paths (engine thread). A drag is a *selection*, never an auto-lookup. */
    private fun showSelectionResult(sel: Selection, emptyMsg: String, captured: StudySelectionTarget, range: String? = null) {
        if (!valid(captured)) return
        host.diag { "DIAG text selection boxes=${sel.boxes.size}" }
        host.clearFirmwareInk() // wipe the firmware ink the select gesture left behind
        host.renderAndBlit()
        if (!valid(captured)) return
        if (sel.isEmpty) {
            host.refreshPanel()
            runOnUiThread { Toast.makeText(activity, emptyMsg, Toast.LENGTH_SHORT).show() }
            return
        }
        drawTextSelectionBoxes(sel.boxes) // show what was caught, then offer actions
        host.refreshPanel()
        runOnUiThread { if (valid(captured)) showTextSelectionActions(sel, captured, range) }
    }

    /** Shade the selected printed-text boxes over the cached page (so the user sees the catch). */
    private fun drawTextSelectionBoxes(boxes: List<SelBox>) {
        val fill = Paint().apply { color = Color.argb(60, 0, 0, 0); style = Paint.Style.FILL }
        host.overlayOnPage { canvas ->
            for (b in boxes) {
                canvas.drawRect(host.nToVx(b.x0), host.nToVy(b.y0), host.nToVx(b.x1), host.nToVy(b.y1), fill)
            }
        }
    }

    /** Action sheet for circled printed text: Define · Copy · Highlight (UI thread). */
    private fun showTextSelectionActions(sel: Selection, captured: StudySelectionTarget, range: String?) {
        val snippet = sel.text.trim().replace(Regex("\\s+"), " ")
        // Define is a per-word action — it makes no sense for a multi-line selection, so a multi-line
        // catch (more than one line box) offers only Copy + Highlight.
        val basic = if (sel.boxes.size > 1) listOf("Copy", "Highlight", "Create flashcard")
        else listOf("Define", "Copy", "Highlight", "Create flashcard")
        val excerptMenu = StudyExcerptMenu(range)
        val items = (basic + StudyR410Routes.actions(range) + excerptMenu.labels() + "Clear multi-page excerpt").toTypedArray()
        textDialog?.dismiss()
        textDialog = AlertDialog.Builder(activity, R.style.InkDialog)
            .setTitle(if (snippet.length > 42) snippet.take(42) + "…" else snippet)
            .setAdapter(studyChoiceAdapter(activity, items)) { _, which ->
                if (!valid(captured)) { Toast.makeText(activity, "Selection is no longer current", Toast.LENGTH_SHORT).show(); return@setAdapter }
                when (items[which]) {
                    "Define" -> host.defineSelectionText(snippet)
                    "Copy" -> copyTextToClipboard(sel.text)
                    "Highlight" -> host.engineExecute { if (validOnEngine(captured)) highlightTextBoxes(sel, captured, range) }
                    "Create flashcard" -> host.sendExcerpt(captured, sel.text, range)
                    StudyR410Routes.NOTE -> host.sendExcerptFor(captured, sel.text, range, StudyR410Routes.Destination.NOTEBOOK)
                    StudyR410Routes.TUTOR -> host.sendExcerptFor(captured, sel.text, range, StudyR410Routes.Destination.TUTOR)
                    "Clear multi-page excerpt" -> host.clearPageExcerpt()
                    else -> excerptMenu.dispatch(items[which],
                        { locator, finish -> host.pageExcerpt(captured, sel.text, locator, finish) },
                        { locator, step -> host.continuousPdf(captured, locator, StudyContinuousPdfDraft.Step.valueOf(step.name)) },
                        { locator, step -> host.continuousEpub(captured, locator, sel.text, StudyContinuousPdfDraft.Step.valueOf(step.name)) })
                }
            }
            // Any dismissal (action chosen or cancelled) clears the box overlay; a Highlight redraws
            // it with the real annotation, a Define opens the dict card over the cleared page.
            .setOnDismissListener { if (valid(captured)) host.engineExecute { if (valid(captured)) host.repaintPanel() } }
            .show()
        val pane = StudyR411Layout.selectionWidthDp(activity.resources.configuration.screenWidthDp)
        if (pane > 0) textDialog?.window?.apply {
            positionStudySelection(this, pane, activity.resources.displayMetrics.density,
                activity.window.decorView.height, sel.boxes) { host.nToVy(it) }
        }
    }

    /** Copy printed-text selection to the system clipboard. */
    private fun copyTextToClipboard(text: String) {
        val cm = activity.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
        cm.setPrimaryClip(android.content.ClipData.newPlainText("inkread", text))
        Toast.makeText(activity, "Copied", Toast.LENGTH_SHORT).show()
    }

    /**
     * Highlight circled printed text by laying one translucent highlighter stroke across each text
     * box (engine thread) — reusing the ink highlighter's persistence + PDF export path, so no new
     * annotation subsystem is needed. The band width matches the line height; colour follows the
     * highlighter's current swatch.
     */
    private fun highlightTextBoxes(sel: Selection, captured: StudySelectionTarget, range: String?) {
        if (host.docHandle == 0L || sel.boxes.isEmpty()) return
        val color = host.highlightColor
        try {
            for (b in sel.boxes) {
                val midY = (b.y0 + b.y1) / 2f
                val widthNorm = (b.y1 - b.y0) * host.viewH / host.viewW.coerceAtLeast(1) // line height as a page-space width
                NativeBridge.nativeInkBeginStroke(host.docHandle, ReaderActivity.CORE_TOOL_HIGHLIGHTER, color, widthNorm, System.currentTimeMillis())
                NativeBridge.nativeInkAddPoint(host.docHandle, b.x0, midY, 1.0f, Float.NaN, Float.NaN, 0)
                NativeBridge.nativeInkAddPoint(host.docHandle, b.x1, midY, 1.0f, Float.NaN, Float.NaN, 0)
                NativeBridge.nativeInkEndStroke(host.docHandle)
            }
            host.scheduleInkFlush() // deferred autosave: persist the baked bands on the trailing debounce
            host.diag { "DIAG highlighted ${sel.boxes.size} text boxes" }
            host.registerHighlight(captured, sel.text, range)
        } catch (e: RuntimeException) {
            Log.e(TAG, "Text highlight failed")
        }
        host.clearFirmwareInk(); host.repaintPanel()
    }

    /** Adopt `ids` as the selection, refresh the box, and show/update the selection toolbar (engine). */
    private fun setSelection(ids: IntArray, captured: StudySelectionTarget?) {
        if (!validOnEngine(captured)) return
        inkTarget = captured
        selectedIds = ids
        selectionBounds = if (ids.isEmpty()) FloatArray(0) else try {
            NativeBridge.nativeInkSelectionBounds(host.docHandle, ids)
        } catch (e: RuntimeException) {
            FloatArray(0)
        }
        host.clearFirmwareInk() // wipe the firmware ink left by drawing the lasso loop
        host.repaintPanel()
        runOnUiThread {
            if (!valid(captured)) return@runOnUiThread
            if (selectedIds.isEmpty()) {
                host.dismissSelectionToolbar()
                if (host.activeTool == Tool.LASSO) {
                    Toast.makeText(activity, "Nothing selected — circle around your writing", Toast.LENGTH_SHORT).show()
                }
            } else {
                showSelectionToolbar()
            }
        }
    }

    /** Position the selection toolbar over the selection's pixel bounds (UI thread). */
    private fun showSelectionToolbar() {
        if (!valid(inkTarget)) return
        val b = selectionBounds
        if (b.size != 4) return
        val rect = RectF(host.nToVx(b[0]), host.nToVy(b[1]), host.nToVx(b[2]), host.nToVy(b[3]))
        val captured = inkTarget
        host.engineExecute {
            if (!validOnEngine(captured)) return@engineExecute
            val canPaste = try { NativeBridge.nativeInkHasClipboard(host.docHandle) } catch (e: RuntimeException) { false }
            runOnUiThread { if (valid(captured)) host.showSelectionToolbar(rect, canPaste) }
        }
    }

    /** Apply a drag-move of the selection by a view-px delta (engine thread + autosave). */
    private fun applySelectionMove(dxPx: Float, dyPx: Float) {
        val captured = inkTarget
        val ids = selectedIds
        if (!valid(captured) || ids.isEmpty() || host.viewW == 0 || host.viewH == 0) return
        val dx = dxPx / (host.viewW * host.zoom); val dy = dyPx / (host.viewH * host.zoom)
        host.engineExecute {
            if (!validOnEngine(captured)) return@engineExecute
            val changed = try {
                NativeBridge.nativeInkMoveSelection(host.docHandle, ids, dx, dy)
            } catch (e: RuntimeException) {
                Log.e(TAG, "Ink selection move failed"); false
            }
            if (changed) setSelection(ids, captured) // recompute bounds + re-show toolbar at the new spot
        }
    }

    /** Handle a tap on the floating selection toolbar (UI thread → engine). */
    fun onSelectionAction(action: SelAction) {
        val captured = inkTarget
        if (!valid(captured)) return
        val ids = selectedIds
        when (action) {
            SelAction.DONE -> host.engineExecute { if (validOnEngine(captured)) clearSelectionAndRender() }
            SelAction.SELECT_ALL -> host.engineExecute {
                if (!validOnEngine(captured)) return@engineExecute
                val all = try { NativeBridge.nativeInkSelectAll(host.docHandle) } catch (e: RuntimeException) { IntArray(0) }
                setSelection(all, captured)
            }
            SelAction.DELETE -> if (ids.isNotEmpty()) host.engineExecute {
                if (!validOnEngine(captured)) return@engineExecute
                try { NativeBridge.nativeInkDeleteSelection(host.docHandle, ids) } catch (e: RuntimeException) {}
                clearSelectionAndRender()
            }
            SelAction.CUT -> if (ids.isNotEmpty()) host.engineExecute {
                if (!validOnEngine(captured)) return@engineExecute
                try { NativeBridge.nativeInkCutSelection(host.docHandle, ids) } catch (e: RuntimeException) {}
                clearSelectionAndRender()
            }
            SelAction.COPY -> if (ids.isNotEmpty()) host.engineExecute {
                if (!validOnEngine(captured)) return@engineExecute
                try { NativeBridge.nativeInkCopySelection(host.docHandle, ids) } catch (e: RuntimeException) {}
                runOnUiThread { if (valid(captured)) showSelectionToolbar() } // refresh Paste-enabled state
            }
            SelAction.PASTE -> host.engineExecute {
                if (!validOnEngine(captured)) return@engineExecute
                val newIds = try { NativeBridge.nativeInkPaste(host.docHandle, PASTE_OFFSET, PASTE_OFFSET) } catch (e: RuntimeException) { IntArray(0) }
                if (newIds.isNotEmpty()) setSelection(newIds, captured) else runOnUiThread { showSelectionToolbar() }
            }
            // Save the PDF text under the selection into the Supernote Digest; keep the selection up.
            SelAction.DIGEST -> if (ids.isNotEmpty()) host.addDigest(host.currentPage, selectionBounds.copyOf())
        }
    }

    /** Undo the last ink edit (from the tool pill). Global — refreshes any active selection too. */
    fun inkUndo() = host.engineExecute {
        try { NativeBridge.nativeInkUndo(host.docHandle); host.scheduleInkFlush() } catch (e: RuntimeException) {}
        refreshSelectionAfterHistory()
    }

    /** Redo the last undone ink edit (from the tool pill). */
    fun inkRedo() = host.engineExecute {
        try { NativeBridge.nativeInkRedo(host.docHandle); host.scheduleInkFlush() } catch (e: RuntimeException) {}
        refreshSelectionAfterHistory()
    }

    /** After undo/redo, the selected strokes may have changed; re-render and re-anchor the toolbar. */
    private fun refreshSelectionAfterHistory() {
        if (selectedIds.isEmpty()) { clearSelectionAndRender(); return }
        setSelection(selectedIds, inkTarget)
    }

    /**
     * Drop the selection + toolbar and re-render the page (engine thread).
     *
     * The firmware overlay is cleared before the repaint, as [setSelection] does. Pen strokes stay
     * on that overlay until the next page render, so after an undo, delete or cut it still holds the
     * strokes the core just removed, and the firmware shows them again the next time the pen touches
     * the panel (#254). The repaint bakes every committed stroke from the core, so clearing loses
     * nothing.
     */
    private fun clearSelectionAndRender() {
        invalidate()
        host.clearFirmwareInk()
        host.repaintPanel()
        runOnUiThread { host.dismissSelectionToolbar() }
    }

    // ===== Define-tool text selection (RR12 / ADR-INKREAD-0009 D4) =====

    /** Accumulate the selection stroke; finalize on UP (or a debounced pause if UP is swallowed). */
    fun captureSelection(e: MotionEvent) {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                invalidate()
                gestureTarget = target()
                selBuf.clear()
                selBuf.add(e.x); selBuf.add(e.y)
                armSelectionTimeout()
            }
            MotionEvent.ACTION_MOVE -> {
                if (!valid(gestureTarget)) return
                for (i in 0 until e.historySize) {
                    selBuf.add(e.getHistoricalX(i)); selBuf.add(e.getHistoricalY(i))
                }
                selBuf.add(e.x); selBuf.add(e.y)
                armSelectionTimeout()
                host.drawLivePath(selBuf, lassoPaint) // dashed select line (firmware EMR ink suppressed)
            }
            MotionEvent.ACTION_CANCEL -> { invalidate(); host.engineExecute { host.clearFirmwareInk(); host.repaintPanel() } }
            MotionEvent.ACTION_UP -> {
                if (!valid(gestureTarget)) return
                selBuf.add(e.x); selBuf.add(e.y)
                mainHandler.removeCallbacks(selectionFinalize)
                finalizeSelection()
            }
        }
    }

    private fun armSelectionTimeout() {
        mainHandler.removeCallbacks(selectionFinalize)
        mainHandler.postDelayed(selectionFinalize, ReaderActivity.STROKE_PAUSE_MS)
    }

    /** Decide tap vs. drag and dispatch the lookup; stays in the (sticky) Define tool (UI thread). */
    private fun finalizeSelection() {
        if (selBuf.size < 2) { selBuf.clear(); return }
        val captured = gestureTarget
        gestureTarget = null
        if (captured == null || !valid(captured)) { selBuf.clear(); return }
        val pts = selBuf.toFloatArray()
        selBuf.clear()
        val w = host.surfaceW.toFloat()
        val h = host.surfaceH.toFloat()
        // Define is a sticky tool (ADR-INKREAD-0010): stay in select mode + keep firmware ink
        // released until the user picks another tool from the palette.
        if (w <= 0f || h <= 0f) return

        var minX = pts[0]; var maxX = pts[0]; var minY = pts[1]; var maxY = pts[1]
        var i = 0
        while (i + 1 < pts.size) {
            minX = min(minX, pts[i]); maxX = max(maxX, pts[i])
            minY = min(minY, pts[i + 1]); maxY = max(maxY, pts[i + 1])
            i += 2
        }
        val dragged = (maxX - minX) > w * 0.03f || (maxY - minY) > h * 0.02f
        if (dragged) {
            // A drag is a text *selection*, not a one-word lookup: show the caught text + the
            // Copy/Highlight (and Define for one line) sheet, never an auto dict card.
            val multiLine = (maxY - minY) > h * MULTILINE_DRAG_FRAC
            if (multiLine) {
                // The core sweeps from the drag's start point to its lift point: whole lines through
                // to the line before the lift, the lift line clipped to its word, gaps filled.
                val sx = host.vToNx(pts[0]); val sy = host.vToNy(pts[1])
                val ex = host.vToNx(pts[pts.size - 2]); val ey = host.vToNy(pts[pts.size - 1])
                host.engineExecute { if (valid(captured)) presentLineSpanSelection(captured, sx, sy, ex, ey, "No text under the selection") }
            } else {
                // Single-line drag: the dragged horizontal span on that one line.
                val r = floatArrayOf(host.vToNx(minX), host.vToNy(minY), host.vToNx(maxX), host.vToNy(maxY))
                host.engineExecute { if (valid(captured)) presentTextSelection(captured, r[0], r[1], r[2], r[3], "No text under the selection") }
            }
        } else {
            // A single still tap is a word lookup (the dict card).
            val page = host.currentPage
            val nx = host.vToNx(pts[0]); val ny = host.vToNy(pts[1])
            host.engineExecute { if (validOnEngine(captured)) host.defineWord(page, nx, ny) }
            // Wipe the firmware ink the define gesture left behind (it never becomes an annotation).
            host.engineExecute { host.clearFirmwareInk(); host.repaintPanel() }
        }
    }

    companion object {
        private const val TAG = "LassoController"

        /** Drag vertical span (frac of height) above which it's a multi-line → line-span select. */
        const val MULTILINE_DRAG_FRAC = 0.045f

        /** Lasso: start-to-lift distance (normalized) above which the gesture is an open drag
         *  (vs a closed loop). */
        const val OPEN_DRAG_FRAC = 0.08f

        /** Normalized offset so a paste lands just beside the source. */
        const val PASTE_OFFSET = 0.03f
    }
}

/** Keep the wide menu on the approved end edge, clear of the selected rows where space permits. */
internal fun positionStudySelection(window: android.view.Window, widthDp: Int, density: Float,
                                    height: Int, boxes: List<SelBox>, toView: (Float) -> Float) {
    if (boxes.isEmpty() || height <= 0) return
    val top = boxes.minOf { toView(it.y0) }
    val bottom = boxes.maxOf { toView(it.y1) }
    val extent = StudyR411Layout.signedPanelHeight(height, density, top, bottom)
    val edge = if (extent > 0) android.view.Gravity.BOTTOM else android.view.Gravity.TOP
    window.setGravity(android.view.Gravity.END or edge)
    window.setLayout((widthDp * density).toInt(), kotlin.math.abs(extent))
}
