/* SPDX-License-Identifier: AGPL-3.0-only */
package dev.jraghavan.inkread

import android.os.Bundle
import android.os.Looper
import android.view.SurfaceHolder
import android.view.View
import android.view.ViewGroup
import androidx.core.view.isInvisible
import android.widget.FrameLayout
import java.util.concurrent.ExecutorService
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode

/** Only hardware calls are substituted. This Activity is not registered or shipped. */
class StudyR481ReaderFixtureActivity : ReaderActivity() {
    var startupCalls=0
    val writable=mutableListOf<Boolean>()
    val rebuilds=AtomicInteger()
    val failures=AtomicInteger()
    val failNext=AtomicBoolean()
    val saveCalls=AtomicInteger()
    val failNextSave=AtomicBoolean()
    override fun persistNativeStudyInk(handle: Long) {
        check(Thread.currentThread().name=="inkread-engine")
        check(handle==1L)
        saveCalls.incrementAndGet()
        if(failNextSave.getAndSet(false)) throw IllegalStateException("Synthetic persistence failure")
        // Release the test-only sentinel before the real lifecycle closes. No native handle
        // is ever manufactured, and production close/save behaviour is exercised on device.
        ReaderActivity::class.java.getDeclaredField("docHandle").apply {isAccessible=true}.setLong(this,0L)
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        setTheme(R.style.InkRead)
        super.onCreate(savedInstanceState)
    }
    override fun verifyNativeStartup() { startupCalls++ }
    override fun setFirmwareWritable(writable: Boolean) { this.writable.add(writable) }
    // No synthetic native document can be opened on a host JVM. Keep the real view tree
    // and surface creation, but never issue the ARM open/render call against a fake handle.
    override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {}
    override fun rebuildNativeChromePage() {
        check(Thread.currentThread().name=="inkread-engine")
        rebuilds.incrementAndGet()
        if(failNext.getAndSet(false)) {
            failures.incrementAndGet()
            throw IllegalStateException("Synthetic hardware boundary failure")
        }
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[27],qualifiers="w1000dp-h1200dp")
@LooperMode(LooperMode.Mode.PAUSED)
class StudyR481ReaderLifecycleHostTest {
    private fun field(name:String)=ReaderActivity::class.java.getDeclaredField(name).apply {isAccessible=true}
    private fun views(root:View):List<View> = listOf(root)+if(root is ViewGroup)
        (0 until root.childCount).flatMap {views(root.getChildAt(it))} else emptyList()
    private fun named(root:View,label:String)=views(root).single{it.contentDescription?.toString()==label}
    private fun settle(root:View,engine:ExecutorService) {
        // Real traversals, real posted callbacks and a real engine barrier, with bounded
        // virtual time below the deferred ink-save timeout for the fixture handle.
        repeat(5) {
            val dm=root.resources.displayMetrics
            root.measure(View.MeasureSpec.makeMeasureSpec(dm.widthPixels,View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(dm.heightPixels,View.MeasureSpec.EXACTLY))
            root.layout(0,0,dm.widthPixels,dm.heightPixels)
            shadowOf(Looper.getMainLooper()).idle()
            engine.submit {}.get(5,TimeUnit.SECONDS)
        }
    }

    @Test fun actualReaderControlsFocusResumeAndRecovery() {
        val previousScale=Ink.uiScale
        val controller=Robolectric.buildActivity(StudyR481ReaderFixtureActivity::class.java)
        val activity=controller.get()
        val engine=field("engine").get(activity) as ExecutorService
        var resumed=false
        fun handle(value:Long) {
            // Do not allow any queued native save or close to see the synthetic handle.
            engine.submit {field("docHandle").setLong(activity,value)}.get(5,TimeUnit.SECONDS)
        }
        try {
            controller.setup().visible()
            resumed=true
            assertEquals(1,activity.startupCalls)
            assertFalse(activity.isFinishing)
            val root=field("controlsHost").get(activity) as FrameLayout
            val bar=field("bottomBar").get(activity) as BottomBarController
            val lifecycle=field("chromeLifecycle").get(activity) as ReaderChromeLifecycle
            val stylus=field("stylus").get(activity) as StylusInkController
            field("lastStylusMs").setLong(activity,-10000L)
            settle(root,engine)
            val puck="Tools — tap to open, drag to move"
            views(root).singleOrNull{it.contentDescription?.toString()==puck}?.let{assertTrue(it.performClick())}
            settle(root,engine)
            assertTrue(named(root,"Pen").isShown)
            assertTrue(named(root,"Eraser").isShown)
            assertTrue(lifecycle.penWritable(true))
            assertEquals(true,activity.writable.last())
            assertTrue(activity.rebuilds.get()==0)
            field("pageCount").setInt(activity,1)
            handle(1L)
            fun recoverAfter(before:Int) {
                repeat(3) {
                    settle(root,engine)
                    if(activity.rebuilds.get()>before)return
                    shadowOf(Looper.getMainLooper()).idleFor(100,TimeUnit.MILLISECONDS)
                }
                settle(root,engine)
                assertTrue("Real layout/engine recovery did not reach the hardware boundary",activity.rebuilds.get()>before)
            }
            fun open() {
                val before=activity.rebuilds.get()
                assertTrue(named(root,"Reader controls").performClick())
                assertTrue(bar.controlsShowing)
                assertFalse(lifecycle.penWritable(true))
                assertEquals(false,activity.writable.last())
                recoverAfter(before)
                // The native autosave is not part of this fixture. Keep it out of the
                // pending queue; the physical suite exercises actual persisted ink.
                stylus.cancelPendingOnPause();stylus.resumeCapture()
            }
            open()
            assertEquals(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS,root.getChildAt(0).importantForAccessibility)
            val beforeFocus=activity.rebuilds.get()
            activity.onWindowFocusChanged(false)
            activity.onWindowFocusChanged(true)
            assertEquals(false,activity.writable.last())
            recoverAfter(beforeFocus)
            val beforeBack=activity.rebuilds.get()
            activity.failNext.set(true)
            activity.onBackPressed()
            assertFalse(activity.isFinishing)
            assertFalse(bar.controlsShowing)
            assertTrue(lifecycle.penWritable(true))
            assertEquals(true,activity.writable.last())
            recoverAfter(beforeBack)
            assertEquals(1,activity.failures.get())
            assertTrue(named(root,"Pen").isShown)
            assertTrue(named(root,"Eraser").isShown)
            assertEquals(View.IMPORTANT_FOR_ACCESSIBILITY_AUTO,root.getChildAt(0).importantForAccessibility)
            // A subsequent actual transition must recover despite the earlier failure.
            open()
            val actualPalette = named(root,"Reader controls").parent as View
            assertTrue("Expanded palette must be hidden while modal",actualPalette.isInvisible)
            assertFalse(actualPalette.isEnabled)
            assertEquals(ViewGroup.FOCUS_BLOCK_DESCENDANTS,(actualPalette as ViewGroup).descendantFocusability)
            assertEquals(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS,actualPalette.importantForAccessibility)
            handle(0L)
            controller.pause();resumed=false
            assertFalse(bar.controlsShowing)
            assertFalse(lifecycle.penWritable(true))
            // The overlay is already dismissed; its palette state must be restored even
            // though the lifecycle correctly forbids a foreground repaint while paused.
            assertEquals("Paused modal dismissal must unblock the palette",View.VISIBLE,actualPalette.visibility)
            assertTrue(actualPalette.isEnabled)
            assertEquals(ViewGroup.FOCUS_BEFORE_DESCENDANTS,(actualPalette as ViewGroup).descendantFocusability)
            assertEquals(View.IMPORTANT_FOR_ACCESSIBILITY_AUTO,actualPalette.importantForAccessibility)
            controller.resume();resumed=true
            settle(root,engine)
            assertEquals(true,activity.writable.last())
            assertTrue("Reader controls must be visible after modal pause/resume",named(root,"Reader controls").isShown)
            assertTrue(named(root,"Pen").isShown)
            assertTrue(named(root,"Eraser").isShown)
            assertFalse(activity.isFinishing)
        } finally {
            handle(0L)
            if(resumed)controller.pause()
            controller.stop().destroy()
            assertTrue("Reader engine did not terminate",engine.awaitTermination(5,TimeUnit.SECONDS))
            Ink.uiScale=previousScale
        }
    }
}
