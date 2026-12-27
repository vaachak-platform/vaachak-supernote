/* SPDX-License-Identifier: AGPL-3.0-only */
package dev.jraghavan.inkread

import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import java.util.concurrent.ExecutorService
import java.util.concurrent.TimeUnit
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
class StudyR482SaveHostTest {
    private fun field(name:String)=ReaderActivity::class.java.getDeclaredField(name).apply {isAccessible=true}
    private fun views(root:View):List<View> = listOf(root)+if(root is ViewGroup)
        (0 until root.childCount).flatMap {views(root.getChildAt(it))} else emptyList()
    private fun named(root:View,label:String)=views(root).single{it.contentDescription?.toString()==label}
    private fun settle(root:View,engine:ExecutorService) {
        repeat(5) {
            val dm=root.resources.displayMetrics
            root.measure(View.MeasureSpec.makeMeasureSpec(dm.widthPixels,View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(dm.heightPixels,View.MeasureSpec.EXACTLY))
            root.layout(0,0,dm.widthPixels,dm.heightPixels)
            shadowOf(Looper.getMainLooper()).idle()
            engine.submit {}.get(5,TimeUnit.SECONDS)
        }
    }

    @Test fun explicitSaveIsDistinctFromBackAndRetainsFailedInk() {
        val previousScale=Ink.uiScale
        val controller=Robolectric.buildActivity(StudyR481ReaderFixtureActivity::class.java)
        val activity=controller.get()
        val engine=field("engine").get(activity) as ExecutorService
        fun setHandle(value:Long) {engine.submit {field("docHandle").setLong(activity,value)}.get(5,TimeUnit.SECONDS)}
        var resumed=false
        try {
            controller.setup().visible()
            resumed=true
            assertEquals(1,activity.startupCalls)
            val root=field("controlsHost").get(activity) as FrameLayout
            val bar=field("bottomBar").get(activity) as BottomBarController
            val stylus=field("stylus").get(activity) as StylusInkController
            field("lastStylusMs").setLong(activity,-10000L)
            settle(root,engine)
            views(root).singleOrNull{it.contentDescription?.toString()=="Tools — tap to open, drag to move"}?.let{assertTrue(it.performClick())}
            settle(root,engine)
            field("pageCount").setInt(activity,1)
            setHandle(1L)
            val palette=field("toolPalette").get(activity) as ToolPalette
            val parked=palette.placement()
            fun open():View {
                val reader=root.getChildAt(0)
                val staleSave=named(reader,"Save & back")
                val staleEraser=named(reader,"Eraser")
                val staleGrip=named(reader,"Collapse / move tools")
                assertTrue(named(root,"Reader controls").performClick())
                settle(root,engine)
                assertTrue(bar.controlsShowing)
                assertFalse(staleSave.isShown)
                assertFalse(staleEraser.isShown)
                assertFalse(staleGrip.isShown)
                val beforeSaves=activity.saveCalls.get()
                val originalTool=palette.current
                staleSave.performClick();staleEraser.performClick();staleGrip.performClick()
                assertEquals(beforeSaves,activity.saveCalls.get())
                assertEquals(originalTool,palette.current)
                assertTrue(bar.controlsShowing)
                assertFalse(activity.isFinishing)
                assertEquals(parked,palette.placement())
                val panel=views(root).single{it.tag=="study-reader-controls-panel"}
                val save=named(panel,"Save & back")
                assertNotSame(named(root.getChildAt(0),"Save & back"),save)
                return save
            }
            open()
            activity.onBackPressed()
            settle(root,engine)
            assertFalse(bar.controlsShowing)
            assertFalse(activity.isFinishing)
            assertEquals("System Back only dismisses the controls",0,activity.saveCalls.get())
            assertEquals(parked,palette.placement())
            assertTrue(named(root,"Pen").isShown)
            // No native deferred autosave against the synthetic handle.
            stylus.cancelPendingOnPause();stylus.resumeCapture()
            val failingSave=open()
            activity.failNextSave.set(true)
            assertTrue(failingSave.performClick())
            settle(root,engine)
            assertEquals(1,activity.saveCalls.get())
            assertEquals(1L,field("docHandle").getLong(activity))
            assertFalse("A persistence failure must keep the reader open",activity.isFinishing)
            assertFalse(field("closingStudy").getBoolean(activity))
            assertFalse(bar.controlsShowing)
            assertEquals(true,activity.writable.last())
            assertTrue(named(root,"Pen").isShown)
            val retry=open()
            assertTrue(retry.performClick())
            // A repeated action before the main-loop completion must not enqueue a second save.
            retry.performClick()
            engine.submit {}.get(5,TimeUnit.SECONDS)
            shadowOf(Looper.getMainLooper()).idle()
            assertEquals("Exactly one new persistence attempt after explicit retry",2,activity.saveCalls.get())
            assertTrue(activity.isFinishing)
            assertFalse(bar.controlsShowing)
        } finally {
            setHandle(0L)
            if(resumed)controller.pause()
            controller.stop().destroy()
            assertTrue(engine.awaitTermination(5,TimeUnit.SECONDS))
            Ink.uiScale=previousScale
        }
    }
}
