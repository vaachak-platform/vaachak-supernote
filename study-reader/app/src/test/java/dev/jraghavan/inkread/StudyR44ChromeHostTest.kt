/* SPDX-License-Identifier: AGPL-3.0-only */
package dev.jraghavan.inkread

import android.app.Activity
import android.os.Looper
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[27],qualifiers="w1000dp-h1200dp")
@LooperMode(LooperMode.Mode.PAUSED)
class StudyR44ChromeHostTest {
    private fun views(root:View):List<View> = listOf(root)+if(root is ViewGroup)
        (0 until root.childCount).flatMap { views(root.getChildAt(it)) } else emptyList()
    private fun named(root:View,label:String):View = views(root).single { it.contentDescription?.toString()==label }
    private fun layout(root:View,w:Int=1404,h:Int=1872) {
        // Drive both traversals: new measured bounds, posted EPD re-add, then
        // final attached layout before asserting stable geometry.
        repeat(5) {
            root.measure(View.MeasureSpec.makeMeasureSpec(w,View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(h,View.MeasureSpec.EXACTLY))
            root.layout(0,0,w,h)
            shadowOf(Looper.getMainLooper()).idle()
        }
    }
    private class LayoutGuardHost(context: android.content.Context): FrameLayout(context) {
        private var insideLayout=false
        var removals=0
            private set
        override fun onLayout(changed:Boolean,l:Int,t:Int,r:Int,b:Int) {
            insideLayout=true
            try {super.onLayout(changed,l,t,r,b)} finally {insideLayout=false}
        }
        override fun removeView(view:View) {
            assertFalse("Re-adding toolbar from inside FrameLayout.onLayout corrupts real attached geometry",insideLayout)
            removals++
            super.removeView(view)
        }
    }
    private fun event(view:View,action:Int) {
        val ev=MotionEvent.obtain(1L,2L,action,10f,10f,0)
        try { assertTrue(view.dispatchTouchEvent(ev)) } finally {ev.recycle()}
    }

    @Test fun paletteTouchCancelAccessibilityAndActions() {
        val controller=Robolectric.buildActivity(Activity::class.java).setup().visible()
        val previousScale=Ink.uiScale
        try {
            val activity=controller.get()
            val host=FrameLayout(activity);activity.setContentView(host)
            Ink.uiScale=0.8f
            var menu=0;var back=0;var undo=0;var redo=0
            val palette=ToolPalette(activity,host,onToolSelected={true},
                onUndo={undo++},onRedo={redo++},onReaderMenu={menu++},onSaveBack={back++})
            layout(host)
            val puck="Tools — tap to open, drag to move"
            val grip="Collapse / move tools"
            val collapsed=named(host,puck)
            assertTrue(collapsed.isClickable && collapsed.isFocusable)
            event(collapsed,MotionEvent.ACTION_DOWN);event(collapsed,MotionEvent.ACTION_CANCEL)
            assertNotNull(named(host,puck))
            event(collapsed,MotionEvent.ACTION_DOWN);event(collapsed,MotionEvent.ACTION_UP);layout(host)
            val labels=listOf("Pen","Eraser","Undo","Redo","Reader controls","Save & back",grip)
            val min=kotlin.math.ceil(60.0*activity.resources.displayMetrics.density.toDouble()).toInt()
            for(label in labels) {
                val target=named(host,label)
                assertTrue("$label below approved target",target.layoutParams.width>=min&&target.layoutParams.height>=min)
                assertTrue("$label not clickable",target.isClickable)
            }
            assertTrue(named(host,"Eraser").performClick());assertEquals(Tool.ERASER,palette.current)
            assertTrue(named(host,"Pen").performClick());assertEquals(Tool.PEN,palette.current)
            assertTrue(named(host,"Undo").performClick());assertTrue(named(host,"Redo").performClick())
            assertTrue(named(host,"Reader controls").performClick());assertTrue(named(host,"Save & back").performClick())
            assertEquals(listOf(1,1,1,1),listOf(undo,redo,menu,back))
            val parked=palette.placement()
            val originalTool=palette.current
            val staleGrip=named(host,grip)
            palette.setModalBlocked(true)
            layout(host)
            assertTrue(labels.all { !named(host,it).isShown })
            for(label in labels) named(host,label).performClick()
            event(staleGrip,MotionEvent.ACTION_DOWN);event(staleGrip,MotionEvent.ACTION_UP)
            assertEquals(originalTool,palette.current)
            assertEquals(listOf(1,1,1,1),listOf(undo,redo,menu,back))
            assertEquals(parked,palette.placement())
            palette.setModalBlocked(false)
            layout(host)
            assertTrue(labels.all { named(host,it).isShown })
            assertEquals(parked,palette.placement())
            // Accessibility uses the identical production click callback, never a QA-only toggle.
            assertTrue(named(host,grip).performClick());layout(host)
            val collapsedPlacement=palette.placement()
            palette.setModalBlocked(true);layout(host)
            assertFalse(named(host,puck).isShown)
            named(host,puck).performClick()
            palette.setModalBlocked(false);layout(host)
            assertEquals(collapsedPlacement,palette.placement())
            assertTrue(named(host,puck).isShown)
            assertTrue(named(host,puck).performClick());layout(host)
            assertNotNull(named(host,grip))
        } finally {Ink.uiScale=previousScale;controller.pause().stop().destroy()}
    }

    @Test fun paletteReattachAfterTraversalRetainsActualVisibleBounds() {
        val controller=Robolectric.buildActivity(Activity::class.java).setup().visible()
        val previousScale=Ink.uiScale
        try {
            val activity=controller.get()
            val host=LayoutGuardHost(activity)
            activity.setContentView(host)
            Ink.uiScale=0.8f
            var repaints=0
            val positions=mutableListOf<ToolPalette.Position>()
            val palette=ToolPalette(activity,host,onToolSelected={true},
                onChrome={repaints++},side=ToolPalette.Anchor.START,
                savedPosition=ToolPalette.Position(0f,0.20f),onMoved={positions.add(it)})
            val dm=activity.resources.displayMetrics
            val puck="Tools — tap to open, drag to move"
            val grip="Collapse / move tools"
            val expanded=listOf(grip,"Pen","Highlight","Eraser","Lasso","Define","Undo","Redo","Reader controls","Save & back")
            fun settled(labels:List<String>) {
                layout(host,dm.widthPixels,dm.heightPixels)
                val placement=requireNotNull(palette.placement()){"Palette parent has zero geometry after layout"}
                assertTrue(placement.right>placement.left && placement.bottom>placement.top)
                val loc=IntArray(2);host.getLocationOnScreen(loc)
                val area=android.graphics.Rect(loc[0],loc[1],loc[0]+host.width,loc[1]+host.height)
                for(label in labels) {
                    val v=named(host,label)
                    assertTrue("$label is not attached or shown",v.isAttachedToWindow && v.isShown)
                    assertTrue("$label has invalid measured dimensions",v.width>0 && v.height>0)
                    v.getLocationOnScreen(loc)
                    assertTrue("$label is outside the host",area.contains(android.graphics.Rect(loc[0],loc[1],loc[0]+v.width,loc[1]+v.height)))
                    val visible=android.graphics.Rect()
                    assertTrue("$label has no actual visible bounds",v.getGlobalVisibleRect(visible))
                    // Integer visible rectangles may round a fractional translation outward by
                    // one pixel. Never accept a visible extent smaller than the measured control.
                    assertTrue("$label visible width: ${visible.width()}, measured: ${v.width}, rect: $visible",
                        visible.width() in v.width..(v.width + 1))
                    assertTrue("$label visible height: ${visible.height()}, measured: ${v.height}, rect: $visible",
                        visible.height() in v.height..(v.height + 1))
                }
            }
            settled(listOf(puck))
            assertTrue("Restore must refresh the actual panel",repaints>0 && host.removals>0)
            assertTrue(named(host,puck).performClick());settled(expanded)
            assertTrue(named(host,grip).performClick());settled(listOf(puck))
            val collapsed=named(host,puck)
            event(collapsed,MotionEvent.ACTION_DOWN);event(collapsed,MotionEvent.ACTION_UP)
            settled(expanded)
            Ink.uiScale=1f
            palette.refreshChrome();settled(expanded)
            val placement=palette.placement()
            val selected=palette.current
            var restored=0
            palette.restoreChrome { restored++ }
            settled(expanded)
            assertEquals(1,restored)
            assertEquals(placement,palette.placement())
            assertEquals(selected,palette.current)
            assertTrue("Final valid placements must be persisted",positions.size>=3)
            assertTrue("Each completed re-add needs a panel refresh",repaints>=4)
        } finally {Ink.uiScale=previousScale;controller.pause().stop().destroy()}
    }

    /** The native PDF/EPUB lasso calls the adapter with the default typography
     * argument, unlike the Home choices which supply an explicit text preset. */
    @Test fun readerSelectionDefaultScaleUsesActualChoiceDialog() {
        val controller=Robolectric.buildActivity(Activity::class.java).setup()
        try {
            val activity=controller.get()
            val labels=arrayOf("Copy","Highlight","Create flashcard","Clear multi-page excerpt")
            var selected:String?=null
            val dialog=android.app.AlertDialog.Builder(activity,R.style.InkDialog)
                .setTitle("Synthetic reader selection")
                .setAdapter(studyChoiceAdapter(activity,labels)) { _,which -> selected=labels[which] }
                .show()
            try {
                val panel = checkNotNull(dialog.window)
                val rows = listOf(SelBox(0f, .25f, 1f, .375f), SelBox(0f, .125f, 1f, .20f))
                positionStudySelection(panel, 440, 1f, 1600, rows) { it * 1600f }
                assertEquals(440, panel.attributes.width)
                assertEquals(android.view.Gravity.BOTTOM, panel.attributes.gravity and android.view.Gravity.VERTICAL_GRAVITY_MASK)
                assertTrue(1600 - panel.attributes.height > 600)
                positionStudySelection(panel, 440, 1f, 1600, rows) { it * 1600f + 900f }
                assertEquals(android.view.Gravity.TOP, panel.attributes.gravity and android.view.Gravity.VERTICAL_GRAVITY_MASK)
                assertTrue(panel.attributes.height in 240 until 1100)
                val list=dialog.listView
                assertEquals(labels.size,list.adapter.count)
                val min=kotlin.math.ceil(60.0*activity.resources.displayMetrics.density.toDouble()).toInt()
                var recycled:View?=null
                for(index in labels.indices) {
                    val row=list.adapter.getView(index,recycled,list) as android.widget.TextView
                    assertEquals(labels[index],row.text.toString())
                    assertEquals(20f*activity.resources.displayMetrics.scaledDensity,row.textSize,0.2f)
                    assertTrue(row.minimumHeight>=min && row.minHeight>=min)
                    row.measure(View.MeasureSpec.makeMeasureSpec(600,View.MeasureSpec.EXACTLY),
                        View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.UNSPECIFIED))
                    assertTrue("Measured native selection row below 60dp",row.measuredHeight>=min)
                    recycled=row
                }
                assertNull("Rendering rows must not activate an action",selected)
                val index=2
                val row=list.adapter.getView(index,recycled,list)
                assertTrue(list.performItemClick(row,index,list.adapter.getItemId(index)))
                assertEquals("Create flashcard",selected)
            } finally {dialog.dismiss()}
        } finally {controller.pause().stop().destroy()}
    }

    @Test fun readerMenuWrapsAndRoutesSaveThroughBack() {
        val controller=Robolectric.buildActivity(Activity::class.java).setup()
        val activity=controller.get()
        var search=0;var zoom=0;var text=0;var jumped=-1;var pages=1;var current=0
        var magnification=true
        var chapterRows=emptyList<Pair<Int,String>>()
        var handle=1L
        var engineCalls=0
        var saveRequests=0
        lateinit var bar:BottomBarController
        val readerHost=FrameLayout(activity)
        val readerLayer=FrameLayout(activity)
        readerHost.addView(readerLayer,FrameLayout.LayoutParams(-1,-1))
        activity.setContentView(readerHost)
        val transitions=mutableListOf<Boolean>()
        val fake=object:BottomBarController.Host {
            override val activity get()=controller.get()
            override val controlsHost get()=readerHost
            override fun controlsVisibilityChanged(showing:Boolean) {transitions.add(showing)}
            override fun saveAndBack() {
                saveRequests++
                assertTrue("Explicit save owner must receive the still-open controls",bar.controlsShowing)
                bar.dismissControls()
                activity.finish()
            }
            override val docHandle get()=handle
            override val pageCount get()=pages // genuine one-page initial host model
            override val currentPage get()=current
            override val chapters get()=chapterRows
            override val bookmarks:Bookmarks?=null
            override val requestedPath:String?="synthetic.pdf"
            override fun engineExecute(block:()->Unit) { engineCalls++;block() }
            override fun postJump(page:Int) {jumped=page}
            override fun repaintPanel() {}
            override fun openPicker() {}
            override fun palmGuard(content:View)=content
            override val magnifiable get()=magnification
            override fun textLarger(){text++}
            override fun textSmaller(){}
            override fun zoomIn(){zoom++}
            override fun zoomOut(){}
            override fun openSearch(){search++}
            override fun openExport(){}
            override fun openDicts(){}
            override fun openAdjust(){}
            override fun refreshNow(){}
            override val autoTurnIntervalSec=0
            override fun startAutoTurn(intervalSec:Int){}
            override fun stopAutoTurn(){}
        }
        try {
            val list=android.widget.ListView(activity)
            val adapter=studyChoiceAdapter(activity,arrayOf("Define","Copy","Clear multi-page excerpt"),1.2f)
            val choice=adapter.getView(0,null,list) as android.widget.TextView
            assertEquals("Define",choice.text.toString())
            val recycled=adapter.getView(1,choice,list) as android.widget.TextView
            assertEquals("Copy",recycled.text.toString())
            assertTrue(recycled.minimumHeight>=kotlin.math.ceil(60.0*activity.resources.displayMetrics.density).toInt())
            assertEquals(24f*activity.resources.displayMetrics.scaledDensity,recycled.textSize,0.2f)
            // The fake host has no Android native library. Exercise the real estimator
            // presentation and boundary arguments with a deterministic host callback;
            // the default callback on the actual reader remains the Rust JNI method.
            val estimateRequests=mutableListOf<Int>()
            bar=BottomBarController(fake) { remaining ->
                estimateRequests.add(remaining)
                remaining*2
            }
            bar.showBottomBar()
            val root=readerHost
            layout(root)
            assertTrue(bar.controlsShowing)
            assertEquals(2, readerHost.childCount)
            assertSame(readerLayer, readerHost.getChildAt(0))
            assertEquals(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS,readerLayer.importantForAccessibility)
            assertEquals(listOf(true),transitions)
            bar.showBottomBar() // duplicate open must not create a second overlay
            assertEquals(2,readerHost.childCount)
            assertEquals(listOf(true),transitions)
            val min=kotlin.math.ceil(60.0*activity.resources.displayMetrics.density.toDouble()).toInt()
            for(label in listOf("Save & back","Marks","Notes","Contents","Search","Zoom −","Zoom +","Export","Dicts","Adjust","Auto","Refresh","Open")){
                val v=named(root,label)
                assertTrue("$label minimum height",v.minimumHeight>=min)
                assertTrue(v.isClickable)
            }
            fun pageButton(view:View,label:String)=views(view).filterIsInstance<android.widget.Button>().single{it.text.toString()==label}
            assertTrue("Unknown or single-page document must not request an estimate",estimateRequests.isEmpty())
            assertFalse(views(root).filterIsInstance<android.widget.TextView>().any{it.text.toString().endsWith("min left")})
            assertFalse(pageButton(root,"Previous page").isEnabled)
            assertFalse(pageButton(root,"Next page").isEnabled)
            assertTrue(pageButton(root,"Jump to page").isEnabled)
            assertTrue(named(root,"Zoom +").performClick());assertEquals(1,zoom);assertTrue(bar.controlsShowing)
            assertTrue(named(root,"Search").performClick());assertEquals(1,search);assertFalse(bar.controlsShowing)
            pages=3;current=1
            bar.showBottomBar();layout(root)
            assertEquals(listOf(1),estimateRequests)
            assertTrue(views(root).filterIsInstance<android.widget.TextView>().any{it.text.toString()=="~2 min left"})
            assertTrue(pageButton(root,"Next page").performClick());assertEquals(2,jumped);assertFalse(bar.controlsShowing)
            bar.showBottomBar();layout(root)
            assertTrue(pageButton(root,"Previous page").performClick());assertEquals(0,jumped);assertFalse(bar.controlsShowing)
            bar.showBottomBar();layout(root)
            assertTrue(pageButton(root,"Jump to page").performClick())
            val jumpDialog=requireNotNull(org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog())
            val pageInput=views(jumpDialog.window!!.decorView).filterIsInstance<android.widget.EditText>().single()
            pageInput.setText("3");assertTrue(jumpDialog.getButton(android.app.AlertDialog.BUTTON_POSITIVE).performClick())
            shadowOf(Looper.getMainLooper()).idle() // AlertDialog dispatches the listener via its Handler
            assertEquals(2,jumped)
            assertFalse(jumpDialog.isShowing)
            current=2
            val estimatesBeforeLastPage=estimateRequests.toList()
            bar.showBottomBar();layout(root)
            assertFalse(pageButton(root,"Next page").isEnabled)
            assertTrue(pageButton(root,"Previous page").isEnabled)
            assertEquals(estimatesBeforeLastPage,estimateRequests)
            assertFalse(views(root).filterIsInstance<android.widget.TextView>().any{it.text.toString().endsWith("min left")})
            assertTrue(bar.dismissControls())
            assertFalse(bar.dismissControls())
            assertEquals(1,readerHost.childCount)
            assertSame(readerLayer,readerHost.getChildAt(0))
            assertEquals(View.IMPORTANT_FOR_ACCESSIBILITY_AUTO,readerLayer.importantForAccessibility)
            bar.showBottomBar()
            assertTrue(readerHost.getChildAt(1).performClick())
            assertFalse(bar.controlsShowing)
            assertEquals(1,readerHost.childCount)
            // Exercise the actual scrubber gesture, both chapter chevrons, and the
            // chapter-row TOC route. Simulate a closed session at the queued JNI boundary.
            chapterRows=listOf(0 to "A",2 to "B");current=1
            bar.showBottomBar();layout(root)
            val seek=views(root).filterIsInstance<android.widget.SeekBar>().single()
            assertTrue(seek.width>0 && seek.height>0)
            val downTime=android.os.SystemClock.uptimeMillis()
            for(action in listOf(MotionEvent.ACTION_DOWN,MotionEvent.ACTION_UP)) {
                val e=MotionEvent.obtain(downTime,downTime,action,
                    (seek.width-seek.paddingRight-1).toFloat(),seek.height/2f,0)
                try {assertTrue(seek.onTouchEvent(e))} finally {e.recycle()}
            }
            assertEquals(2,jumped);assertFalse(bar.controlsShowing)
            bar.showBottomBar();layout(root)
            fun chapterLabel(text:String)=views(root).filterIsInstance<android.widget.TextView>().single{it.text.toString()==text}
            assertTrue(chapterLabel("‹‹").performClick());assertEquals(0,jumped);assertFalse(bar.controlsShowing)
            bar.showBottomBar();layout(root)
            assertTrue(chapterLabel("››").performClick());assertEquals(2,jumped);assertFalse(bar.controlsShowing)
            bar.showBottomBar();layout(root)
            val chapterRow=chapterLabel("Ch 1/2 · A").parent as View
            val beforeToc=engineCalls
            handle=0L
            assertTrue(chapterRow.performClick());assertFalse(bar.controlsShowing)
            assertEquals(beforeToc+1,engineCalls)
            handle=1L
            chapterRows=emptyList()
            magnification=false
            bar.showBottomBar();layout(root)
            assertTrue(named(root,"Text +").performClick());assertEquals(1,text)
            assertTrue(named(root,"Save & back").performClick())
            assertEquals(1,saveRequests)
            assertTrue("Explicit save handler should finish ordinary Activity",activity.isFinishing)
            assertEquals(1,readerHost.childCount)
            assertTrue(transitions.isNotEmpty() && transitions.chunked(2).all { it==listOf(true,false) })
        } finally {controller.pause().stop().destroy()}
    }
}
