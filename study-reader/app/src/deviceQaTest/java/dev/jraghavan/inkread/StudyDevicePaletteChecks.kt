/* SPDX-License-Identifier: AGPL-3.0-only */
package dev.jraghavan.inkread

import android.graphics.Rect
import android.os.SystemClock
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.accessibility.AccessibilityNodeInfo
import android.util.Log
import androidx.test.platform.app.InstrumentationRegistry
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import java.util.concurrent.Callable
import java.util.concurrent.ExecutorService
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.max

/** Real native reader surface, actual touchscreen injection + independent accessibility
 * state. No fake palette state, no fallback from failed touch to a click, no EMR claim. */
internal class StudyDevicePaletteChecks(private val activity: ReaderActivity) {
    private val i = InstrumentationRegistry.getInstrumentation()
    private val engine = field("engine") as ExecutorService
    private val palette = field("toolPalette") as ToolPalette
    private val collapsed = "Tools — tap to open, drag to move"
    private val grip = "Collapse / move tools"
    private val required = setOf("Pen","Eraser","Undo","Redo","Reader controls","Save & back")
    private val paletteOnly = required.minus("Save & back")+setOf(grip,collapsed,"Highlight","Lasso","Define")
    private var menuPlacement:ToolPalette.Placement?=null
    private var menuTool:Tool?=null
    private fun activeRoot() = StudyQaAccessibility.activeRoot(i)
    private val root get() = activity.findViewById<ViewGroup>(android.R.id.content)
    private fun field(name:String)=activity.javaClass.getDeclaredField(name).apply { isAccessible=true }.get(activity)
    private fun ui(block:()->Unit) { i.runOnMainSync { block() };i.waitForIdleSync() }
    private fun views(v:View):List<View> = listOf(v)+if(v is ViewGroup)
        (0 until v.childCount).flatMap {views(v.getChildAt(it))} else emptyList()
    private fun bounds(v:View):Rect {
        val loc=IntArray(2);v.getLocationOnScreen(loc)
        return Rect(loc[0],loc[1],loc[0]+v.width,loc[1]+v.height)
    }
    private fun tool(label:String):View? = views(root).firstOrNull { v ->
        val visible=Rect()
        v.contentDescription?.toString()==label && v.isAttachedToWindow && v.isShown && !v.isLayoutRequested &&
            v.isClickable && v.width>0 && v.height>0 && bounds(root).contains(bounds(v)) &&
            v.getGlobalVisibleRect(visible) && visible.width()>=v.width && visible.height()>=v.height
    }
    private fun details():String {
        var detail=""
        ui { detail="foreground=${activity.hasWindowFocus()}, root=${bounds(root)}, palette=${palette.placement()}, tool=${palette.current}; "+
            views(root).filter { it.contentDescription!=null }.joinToString("; ") { v ->
                val visible=Rect();val shown=v.getGlobalVisibleRect(visible)
                "${v.contentDescription}:parent=${(v.parent as? View)?.let { bounds(it) }},actual=${bounds(v)},visible=$visible,visibleFlag=$shown,attached=${v.isAttachedToWindow},shown=${v.isShown},layoutRequested=${v.isLayoutRequested},clickable=${v.isClickable}"
            } }
        return detail+"; ${StudyQaAccessibility.windowSummary(i)}"
    }
    private fun waitFor(label:String, condition:()->Boolean) {
        val deadline=SystemClock.elapsedRealtime()+35_000L
        while(SystemClock.elapsedRealtime()<deadline) { if(condition())return;SystemClock.sleep(150) }
        fail("$label: ${details()}")
    }
    private fun stable(labels:Set<String>) {
        var previous:List<String>?=null;var count=0
        waitFor("Native palette not stable for $labels") {
            var signature:List<String>?=null
            ui {
                val expected=if(grip in labels) labels+setOf("Highlight","Lasso","Define") else labels
                val found=expected.sorted().map {tool(it)}
                if(palette.placement()!=null && found.all {it!=null && (it.parent as? View)?.let { parent -> parent.width>0 && parent.height>0 && !parent.isLayoutRequested }==true}) signature=found.map { v ->
                    val view=requireNotNull(v)
                    "${view.contentDescription}:${bounds(view)}:${bounds(view.parent as View)}"
                }
            }
            count=if(signature!=null && signature==previous)count+1 else if(signature!=null)1 else 0
            previous=signature;count>=4
        }
    }
    private fun foreground(label: String) {
        waitFor("QA reader does not own active focused window for $label") {
            var focused=false
            ui { focused=activity.hasWindowFocus() && !activity.isFinishing && !activity.isDestroyed }
            val active=activeRoot()
            try { focused && active!=null } finally { active?.recycle() }
        }
    }

    private fun touch(label:String,cancel:Boolean=false) {
        stable(setOf(label))
        foreground(label)
        var target=Rect()
        ui {target=bounds(requireNotNull(tool(label)))}
        val properties=arrayOf(MotionEvent.PointerProperties().apply {id=0;toolType=MotionEvent.TOOL_TYPE_FINGER})
        val coords=arrayOf(MotionEvent.PointerCoords().apply {x=target.exactCenterX();y=target.exactCenterY();pressure=1f;size=0.1f})
        val terminal=if(cancel)MotionEvent.ACTION_CANCEL else MotionEvent.ACTION_UP
        val recording=AtomicReference<StudyQaDispatchEvidence>()
        lateinit var original: Window.Callback
        lateinit var observer: Window.Callback
        ui {
            original=checkNotNull(activity.window.callback)
            observer=object : Window.Callback by original {
                override fun dispatchTouchEvent(event: MotionEvent): Boolean {
                    val count=event.pointerCount
                    val action=event.actionMasked
                    val eventDown=event.downTime
                    val time=event.eventTime
                    val source=event.source
                    val type=if(count>0)event.getToolType(0) else -1
                    val x=event.rawX
                    val y=event.rawY
                    // Passive witness only: forward the original event exactly once, unchanged.
                    val consumed=original.dispatchTouchEvent(event)
                    recording.get()?.observed(eventDown,time,action,source,type,count,x,y,consumed)
                    return consumed
                }
            }
            activity.window.callback=observer
        }
        val down=SystemClock.uptimeMillis()
        val witness=StudyQaDispatchEvidence(down,target.exactCenterX(),target.exactCenterY(),terminal,
            InputDevice.SOURCE_TOUCHSCREEN,MotionEvent.TOOL_TYPE_FINGER)
        recording.set(witness)
        try {
            for(action in listOf(MotionEvent.ACTION_DOWN,terminal)) {
                if(action!=MotionEvent.ACTION_DOWN){SystemClock.sleep(110);coords[0].pressure=0f}
                val event=MotionEvent.obtain(down,SystemClock.uptimeMillis(),action,1,properties,coords,0,0,1f,1f,0,0,InputDevice.SOURCE_TOUCHSCREEN,0)
                try {
                    // Real platform instrumentation injection. No performClick/dispatchTouchEvent
                    // fallback and no direct call into the palette's production listeners.
                    i.sendPointerSync(event)
                } finally {event.recycle()}
            }
            val deadline=SystemClock.elapsedRealtime()+4_000
            while(!witness.complete()&&SystemClock.elapsedRealtime()<deadline)SystemClock.sleep(50)
            assertTrue("Actual window did not consume exact DOWN/${if(cancel) "CANCEL" else "UP"} for $label: ${witness.summary()}",witness.accepted())
        } finally {
            Log.i("StudyQaInput","window-delivery $label cancel=$cancel: ${witness.summary()}")
            ui {
                check(activity.window.callback===observer) { "Reader window callback changed during input witness" }
                activity.window.callback=original
            }
        }
        i.waitForIdleSync()
    }

    private fun accessibleClick(label:String, fromMenu:Boolean=false) {
        var target=Rect()
        if(fromMenu) {
            // The palette contains an identically named button. Resolve the actual
            // measured modal descendant, never the first matching accessibility node.
            waitFor("Actual reader menu action not measured: $label") {
                var ready=false
                ui {
                    val bar=field("bottomBar") as BottomBarController
                    val panel=views(root).singleOrNull {it.tag=="study-reader-controls-panel" && it.isShown && it.isAttachedToWindow}
                    val v=panel?.let {views(it).singleOrNull {child -> child.contentDescription?.toString()==label}}
                    val visible=Rect()
                    if(bar.controlsShowing && panel!=null && v!=null && v.isEnabled && v.isClickable &&
                        v.isShown && v.isAttachedToWindow && !v.isLayoutRequested && v.width>0 && v.height>0 &&
                        v.getGlobalVisibleRect(visible) && visible.width()>=v.width && visible.height()>=v.height &&
                        bounds(panel).contains(bounds(v))) {
                        target=bounds(v);ready=true
                    }
                }
                ready
            }
        } else {
            stable(setOf(label))
            ui {target=bounds(requireNotNull(tool(label)))}
        }
        foreground(label)
        var candidate:AccessibilityNodeInfo?=null
        var observation="no unique matching foreground accessibility control"
        try {
            val deadline=SystemClock.elapsedRealtime()+35_000
            while(candidate==null && SystemClock.elapsedRealtime()<deadline) {
                val root=activeRoot()
                if(root!=null) {
                    val matches=mutableListOf<AccessibilityNodeInfo>()
                    try {
                        fun visit(n:AccessibilityNodeInfo) {
                            if(n.contentDescription?.toString()==label) {
                                val box=Rect().also { n.getBoundsInScreen(it) }
                                val click=n.actionList.any { it.id==AccessibilityNodeInfo.ACTION_CLICK }
                                observation="windowId=${n.windowId},visible=${n.isVisibleToUser},enabled=${n.isEnabled},clickable=${n.isClickable},actionClick=$click,bounds=$box,expected=$target"
                                if(n.isVisibleToUser && n.isClickable && n.isEnabled && click &&
                                    box.contains(target.centerX(),target.centerY()) && target.contains(box.centerX(),box.centerY()))
                                    matches.add(AccessibilityNodeInfo.obtain(n))
                            }
                            for(index in 0 until n.childCount)n.getChild(index)?.let { child ->
                                try {visit(child)} finally {child.recycle()}
                            }
                        }
                        visit(root)
                        if(matches.size==1) {
                            candidate=matches.removeAt(0)
                        } else observation+="; distinctMatches=${matches.size}"
                    } finally {
                        matches.forEach {it.recycle()}
                        root.recycle()
                    }
                } else observation="no active target package root; ${StudyQaAccessibility.windowSummary(i)}"
                if(candidate==null)SystemClock.sleep(150)
            }
            val node=checkNotNull(candidate) { "Actual accessibility click target unavailable: $label; $observation; ${details()}" }
            assertTrue("Accessibility target became stale: $observation",node.refresh())
            val freshBounds=Rect().also {node.getBoundsInScreen(it)}
            assertTrue("Refreshed accessibility action no longer matches measured control: $observation; refreshed=$freshBounds",
                node.packageName?.toString()==activity.packageName && node.contentDescription?.toString()==label &&
                node.isVisibleToUser && node.isEnabled && node.isClickable &&
                node.actionList.any {it.id==AccessibilityNodeInfo.ACTION_CLICK} &&
                freshBounds.contains(target.centerX(),target.centerY()) && target.contains(freshBounds.centerX(),freshBounds.centerY()))
            val result=node.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            Log.i("StudyQaInput","accessibility-action $label accepted=$result; menu=$fromMenu; $observation")
            assertTrue("Actual accessibility action rejected for $label: $observation; ${details()}",result)
        } finally {candidate?.recycle()}
        i.waitForIdleSync()
    }
    private fun menuHas(label:String):Boolean {
        val node=activeRoot()?:return false
        try {
            if(!node.refresh() || node.packageName?.toString()!=activity.packageName)return false
            fun contains(n:android.view.accessibility.AccessibilityNodeInfo):Boolean {
                if((n.contentDescription?.toString()==label || n.text?.toString()==label) && n.isVisibleToUser)return true
                for(index in 0 until n.childCount)n.getChild(index)?.let {child ->
                    try {if(contains(child))return true}finally{child.recycle()}
                }
                return false
            }
            return contains(node)
        } finally {node.recycle()}
    }
    /** Verify the actual active accessibility tree, not only the container importance flag.
     * All palette-only controls must disappear; Save & back must occur once inside the sheet. */
    private fun modalIsolated():Boolean {
        var panelBounds:Rect?=null
        var hidden=false
        ui {
            val panel=root.findViewWithTag<View>("study-reader-controls-panel")
            val background=(field("controlsHost") as ViewGroup).getChildAt(0)
            val paletteViews=views(background).filter {it.contentDescription?.toString() in paletteOnly+setOf("Save & back")}
            hidden=paletteViews.isNotEmpty() && paletteViews.none {it.isShown}
            if(panel!=null && panel.isShown && panel.isAttachedToWindow && !panel.isLayoutRequested)
                panelBounds=bounds(panel)
        }
        val box=panelBounds?:return false
        if(!hidden)return false
        val node=activeRoot()?:return false
        var leaked=false
        var saves=0
        var saveInside=false
        try {
            fun visit(n:AccessibilityNodeInfo) {
                if(n.isVisibleToUser) {
                    val label=n.contentDescription?.toString()
                    if(label in paletteOnly)leaked=true
                    if(label=="Save & back" && n.isClickable && n.isEnabled) {
                        saves++
                        val b=Rect().also {n.getBoundsInScreen(it)}
                        saveInside=box.contains(b)
                    }
                }
                for(index in 0 until n.childCount)n.getChild(index)?.let { child ->
                    try {visit(child)} finally {child.recycle()}
                }
            }
            visit(node)
        } finally {node.recycle()}
        return !leaked && saves==1 && saveInside
    }
    fun exercise() {
        engine.submit {}.get(90,TimeUnit.SECONDS)
        var expanded=false
        waitFor("Native palette initial layout") {
            var ready=false;ui {expanded=tool(grip)!=null;ready=expanded||tool(collapsed)!=null};ready
        }
        // Independently qualify semantic accessibility activation, then real touch.
        if(expanded) accessibleClick(grip)
        stable(setOf(collapsed))
        touch(collapsed,cancel=true);stable(setOf(collapsed))
        accessibleClick(collapsed);stable(required+grip)
        accessibleClick(grip);stable(setOf(collapsed))
        touch(collapsed);stable(required+grip)
        touch("Eraser")
        waitFor("Actual eraser touch not selected") {var ok=false;ui {ok=palette.current==Tool.ERASER};ok}
        engine.submit {}.get(90,TimeUnit.SECONDS)
        touch("Pen")
        waitFor("Actual pen touch not selected") {var ok=false;ui {ok=palette.current==Tool.PEN};ok}
        engine.submit {}.get(90,TimeUnit.SECONDS)
        touch("Undo");engine.submit {}.get(90,TimeUnit.SECONDS)
        touch("Redo");engine.submit {}.get(90,TimeUnit.SECONDS)
        stable(required+grip)
    }
    fun physicalProbeAction(label: String) {
        check(StudyVisualCapture.enabled() && label in setOf("Eraser","Undo","Redo"))
        touch(label)
        engine.submit {}.get(90,TimeUnit.SECONDS)
        if (label == "Eraser") ui { check(palette.current == Tool.ERASER) }
    }
    fun openMenu(extra:String?=null) {
        var expanded=false
        waitFor("Native palette initial menu layout") {var ready=false;ui {expanded=tool(grip)!=null;ready=expanded||tool(collapsed)!=null};ready}
        if(!expanded)touch(collapsed)
        stable(required+grip)
        ui {menuPlacement=palette.placement();menuTool=palette.current}
        touch("Reader controls")
        waitFor("Actual reader menu not visible: $extra") {menuHas("Contents") && menuHas("Search") && menuHas("Save & back") && (extra==null||menuHas(extra))}
        waitFor("Background palette not accessibility-modal") {modalIsolated()}
        ui {
            val bar=field("bottomBar") as BottomBarController
            assertTrue("Controls not attached in reader window",bar.controlsShowing)
            assertTrue("Reader lost window focus to controls",activity.hasWindowFocus())
        }
        engine.submit {}.get(90,TimeUnit.SECONDS)
    }
    fun closeMenu() {
        i.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
        waitFor("Reader controls did not close") { var ready=false;ui {ready=tool("Pen")!=null};ready && !menuHas("Contents") }
        stable(required+grip)
        ui {
            assertFalse((field("bottomBar") as BottomBarController).controlsShowing)
            assertEquals("Modal changed palette placement",menuPlacement,palette.placement())
            assertEquals("Modal changed selected tool",menuTool,palette.current)
        }
        engine.submit {}.get(90,TimeUnit.SECONDS)
    }
    /** Exercise the existing native chrome reattach/repaint route, not a synthetic screenshot.
     * Called only after both real platform captures rejected the active notebook raster. */
    fun reopenPaletteAfterBlankRaster() {
        stable(required+grip)
        touch(grip)
        stable(setOf(collapsed))
        touch(collapsed)
        stable(required+grip)
        engine.submit {}.get(90,TimeUnit.SECONDS)
        foreground("notebook raster recovery")
        Log.i("StudyVisualCapture","Actual notebook palette collapsed/reopened and engine drained")
    }

    fun stepPdfZoom(increase: Boolean) {
        accessibleClick(if (increase) "Zoom +" else "Zoom −", fromMenu = true)
        engine.submit {}.get(90,TimeUnit.SECONDS)
        waitFor("Zoom dismissed or exposed underlying controls") { menuHas("Zoom +") && modalIsolated() }
    }
    fun saveFromMenu() {
        accessibleClick("Save & back",fromMenu=true)
        awaitSaved()
    }
    fun saveAndBack() {
        touch("Save & back")
        awaitSaved()
    }
    private fun awaitSaved() {
        val deadline=SystemClock.elapsedRealtime()+90_000
        while(!activity.isDestroyed && SystemClock.elapsedRealtime()<deadline)SystemClock.sleep(120)
        assertTrue("Actual safe Save & back did not finish: closing=${field("closingStudy")}, finishing=${activity.isFinishing}, engineShutdown=${engine.isShutdown}, engineTerminated=${engine.isTerminated}",activity.isDestroyed)
        assertTrue("Reader engine did not close after durable save",engine.awaitTermination(90,TimeUnit.SECONDS))
    }

    /** Distinguishable, test-only committed native mark. Never injected as physical pen input. */
    fun seedFixtureInk(): ByteArray = engine.submit(Callable {
        val handle=field("docHandle") as Long
        val page=NativeBridge.nativeCurrentPage(handle)
        assertTrue(WireCodec.decodeStrokes(NativeBridge.nativeInkStrokesForDraw(handle,page)).isEmpty())
        NativeBridge.nativeInkBeginStroke(handle,ReaderActivity.CORE_TOOL_PEN,0x000000FF,0.012f,1L)
        NativeBridge.nativeInkAddPoints(handle,floatArrayOf(0.30f,0.44f,0.40f,0.44f,0.50f,0.44f,0.60f,0.44f,0.65f,0.44f))
        NativeBridge.nativeInkEndStroke(handle)
        NativeBridge.nativeInkStrokesForDraw(handle,page).also {assertEquals(1,WireCodec.decodeStrokes(it).size)}
    }).get(90,TimeUnit.SECONDS)

    fun assertFixtureInk(expected:ByteArray) {
        val bytes=engine.submit(Callable {
            val handle=field("docHandle") as Long
            NativeBridge.nativeInkStrokesForDraw(handle,NativeBridge.nativeCurrentPage(handle))
        }).get(90,TimeUnit.SECONDS)
        assertArrayEquals("Committed fixture ink changed during chrome lifecycle",expected,bytes)
    }

    fun menuFacts():JSONObject {
        assertTrue("Palette leaked into captured modal window",modalIsolated())
        var result=JSONObject()
        ui {
            val panel=checkNotNull(root.findViewWithTag<View>("study-reader-controls-panel"))
            val b=Rect()
            check(panel.getGlobalVisibleRect(b))
            assertTrue("Panel clipped",b==bounds(panel))
            assertTrue("Panel not docked to bottom",b.bottom==bounds(root).bottom)
            result=JSONObject().put("reader_controls_bounds",JSONArray(listOf(b.left,b.top,b.right,b.bottom)))
                .put("same_window",activity.hasWindowFocus())
        }
        return result
    }

    fun markedNotebookFacts(expected:ByteArray):JSONObject {
        assertFixtureInk(expected)
        val facts=measure()
        ui {
            val surface=field("surfaceView") as View
            val b=bounds(surface)
            assertEquals("Fixture expects fit scale",1f,field("zoom") as Float,0.001f)
            facts.put("fixture_ink_count",1)
                .put("surface_bounds",JSONArray(listOf(b.left,b.top,b.right,b.bottom)))
        }
        return facts
    }

    fun measure():JSONObject {
        var ratio=0.0; val tooling=JSONArray();var keyboardField=false
        ui {
            val surface=field("surfaceView") as View
            val viewport=surface.parent as ViewGroup
            val area=Rect();check(viewport.getGlobalVisibleRect(area));val page=Rect();check(surface.getGlobalVisibleRect(page))
            check(page.intersect(area))
            var blocked=0L
            for(index in 0 until viewport.childCount) {
                val v=viewport.getChildAt(index);if(v===surface || !v.isShown)continue
                val region=Rect()
                if(v.getGlobalVisibleRect(region)&&region.intersect(page))blocked+=region.width().toLong()*region.height()
            }
            ratio=max(0L,page.width().toLong()*page.height()-blocked).toDouble()/(area.width().toLong()*area.height())
            keyboardField=views(viewport).any {it is android.widget.EditText&&it.isShown}
            val density=activity.resources.displayMetrics.density
            val min=kotlin.math.ceil(60.0*density.toDouble()).toInt()
            for(label in required.sorted()) {
                val v=checkNotNull(tool(label)){"Missing measured tool $label"}
                check(v.width>=min&&v.height>=min){"Actual $label below 60dp"}
                val b=bounds(v)
                tooling.put(JSONObject().put("label",label).put("bounds",JSONArray(listOf(b.left,b.top,b.right,b.bottom)))
                    .put("width_dp",v.width/density.toDouble()).put("height_dp",v.height/density.toDouble()))
            }
        }
        assertTrue("Writable canvas lower bound $ratio is below 70%",ratio>=0.70)
        assertFalse("Unexpected visible editing field in ink workspace",keyboardField)
        return JSONObject().put("writable_area_lower_bound",ratio).put("visible_edit_field",keyboardField)
            .put("tools",tooling).put("interactions",JSONArray(listOf("Eraser","Pen","Undo","Redo","Reader controls")))
    }
}
