/* SPDX-License-Identifier: AGPL-3.0-only */
package dev.jraghavan.inkread

import android.content.Intent
import android.os.SystemClock
import android.view.MotionEvent
import android.view.Window
import androidx.test.platform.app.InstrumentationRegistry
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.util.concurrent.Callable
import java.util.concurrent.ExecutorService
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.security.MessageDigest

/** Opt-in, owner-operated physical pen probe. Not part of the 17 automated visual
 * scenarios. No stylus injection, coordinates, pressure values or strokes exported. */
class StudyPhysicalPenProbe {
    private val penDispatch = ArrayList<Long>()
    private val precisionDispatch = ArrayList<Long>()
    private val wholeDispatch = ArrayList<Long>()
    private val eraseQueueNs = java.util.concurrent.ConcurrentHashMap<String, Long>()
    private val i=InstrumentationRegistry.getInstrumentation()
    private val context=i.targetContext
    private fun field(a:ReaderActivity,name:String)=a.javaClass.getDeclaredField(name).apply {isAccessible=true}.get(a)
    private fun until(label:String, test:()->Boolean) {
        val end=SystemClock.elapsedRealtime()+120_000
        while(SystemClock.elapsedRealtime()<end) {
            if(test())return
            SystemClock.sleep(150)
        }
        fail(label)
    }
    private fun open(file:File):ReaderActivity {
        val a=i.startActivitySync(Intent(context,ReaderActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            .putExtra(ReaderActivity.EXTRA_BOOK_PATH,file.absolutePath).putExtra(ReaderActivity.EXTRA_BOOK_ID,file.name)) as ReaderActivity
        until("Native notebook not opened") {(field(a,"docHandle") as Long)!=0L}
        engine(a).submit {}.get(90,TimeUnit.SECONDS)
        return a
    }
    private fun engine(a:ReaderActivity)=field(a,"engine") as ExecutorService
    private fun strokes(a:ReaderActivity):ByteArray=engine(a).submit(Callable {
        NativeBridge.nativeInkStrokesForDraw(field(a,"docHandle") as Long,field(a,"currentPage") as Int)
    }).get(90,TimeUnit.SECONDS)
    private fun close(a:ReaderActivity) {
        if(!a.isDestroyed) {
            if(!a.isFinishing)i.runOnMainSync {a.onBackPressed()}
            until("Reader did not close"){a.isDestroyed}
        }
        assertTrue(engine(a).awaitTermination(90,TimeUnit.SECONDS))
    }
    private fun sha(bytes:ByteArray)=MessageDigest.getInstance("SHA-256").digest(bytes)
        .joinToString("") { "%02x".format(it.toInt() and 255) }

    private fun paths(wire:ByteArray) = WireCodec.decodeStrokes(wire).map { it.points }.toTypedArray()

    // One real erase per phase. Button touches happen outside the observer.
    private fun erase(a:ReaderActivity, before:ByteArray, precision:Boolean):ByteArray {
        val controls=StudyDevicePaletteChecks(a)
        controls.exercise()
        val prefs=DisplayPrefs(context)
        val old=prefs.precisionErase
        try {
            prefs.precisionErase=precision
            controls.physicalProbeAction("Eraser")
            assertArrayEquals(before,strokes(a))
            val completed=AtomicInteger()
            val queue = engine(a)
            val mode = if (precision) "precision" else "whole"
            lateinit var original:Window.Callback
            lateinit var witness:Window.Callback
            i.runOnMainSync {
                original=checkNotNull(a.window.callback)
                witness=object:Window.Callback by original {
                    private var start=-1L
                    private var moved=false
                    override fun dispatchTouchEvent(event:MotionEvent):Boolean {
                        val stylus=event.pointerCount==1 && event.deviceId>=0 &&
                            event.getToolType(0)==MotionEvent.TOOL_TYPE_STYLUS
                        val action=event.actionMasked
                        val down=event.downTime
                        val started = System.nanoTime()
                        val used=original.dispatchTouchEvent(event)
                        val elapsed = System.nanoTime() - started
                        if (!stylus || !used) {start=-1L;moved=false;return used}
                        if (action == MotionEvent.ACTION_MOVE) (if (precision) precisionDispatch else wholeDispatch).add(elapsed)
                        when(action) {
                            MotionEvent.ACTION_DOWN -> {start=down;moved=false}
                            MotionEvent.ACTION_MOVE -> if(start==down)moved=true
                            MotionEvent.ACTION_UP -> {
                                if(start==down && moved) {
                                    // The real erase/repaint has been queued on this single-thread executor.
                                    queue.execute { eraseQueueNs[mode] = System.nanoTime() - started }
                                    completed.incrementAndGet()
                                }
                                start=-1L
                            }
                            MotionEvent.ACTION_CANCEL -> start=-1L
                        }
                        return used
                    }
                }
                a.window.callback=witness
            }
            try {
                val phase=if(precision)"precision" else "whole"
                val marker=File(context.filesDir,"r413-$phase-ready")
                check(marker.createNewFile())
                marker.writeText(phase)
                until("Missing consumed $phase eraser gesture"){completed.get()>0}
                SystemClock.sleep(1200)
                assertEquals(1,completed.get())
            } finally {
                i.runOnMainSync {check(a.window.callback===witness);a.window.callback=original}
            }
            val after=strokes(a)
            StudyEraseEvidence.verify(paths(before),paths(after),precision)
            check(checkNotNull(eraseQueueNs[mode]) > 0L)
            controls.physicalProbeAction("Undo")
            assertArrayEquals("Undo did not restore exact native paths",before,strokes(a))
            controls.physicalProbeAction("Redo")
            assertArrayEquals("Redo changed the erase result",after,strokes(a))
            return after
        } finally {prefs.precisionErase=old}
    }

    @Test fun ownerDrawsAndReopensSyntheticNotebook() {
        assertTrue("Probe requires unique visual QA identity",StudyVisualCapture.enabled())
        StudyQaAccessibility.initialize(i)
        val output=File(context.filesDir,"r47-physical-pen-probe.json")
        val ready=File(context.filesDir,"r47-pen-ready")
        check(!output.exists()&&!ready.exists()) {"Probe already started; use a fresh qualified QA identity"}
        val file=StudyNotebookStore(Books.dir(context),File(StudyWorkspace.root(context),"study-notebook-meta"))
            .create(StudyNotebookStore.Record("R47 physical pen probe",null,null),2)
        val bytes=file.readBytes()
        val a=open(file)
        val complete=AtomicInteger()
        val consumedMoves=AtomicInteger()
        var written=byteArrayOf()
        try {
            val controls=StudyDevicePaletteChecks(a)
            controls.exercise()
            assertEquals("Probe must begin with a blank synthetic page",0,WireCodec.decodeStrokes(strokes(a)).size)
            lateinit var original:Window.Callback
            lateinit var observer:Window.Callback
            // All callbacks execute on the main thread. The witness forwards each
            // event exactly once and counts only complete consumed stylus gestures.
            i.runOnMainSync {
                original=checkNotNull(a.window.callback)
                observer=object:Window.Callback by original {
                    private var began=-1L
                    private var moved=false
                    override fun dispatchTouchEvent(event:MotionEvent):Boolean {
                        val type=if(event.pointerCount==1)event.getToolType(0) else -1
                        val action=event.actionMasked
                        val down=event.downTime
                        val physical=type==MotionEvent.TOOL_TYPE_STYLUS && event.deviceId>=0
                        val started = System.nanoTime()
                        val consumed=original.dispatchTouchEvent(event)
                        val elapsed = System.nanoTime() - started
                        if(!physical || !consumed) {began=-1;moved=false;return consumed}
                        if (action == MotionEvent.ACTION_MOVE) penDispatch.add(elapsed)
                        when(action) {
                            MotionEvent.ACTION_DOWN -> {began=down;moved=false}
                            MotionEvent.ACTION_MOVE -> if(began==down){moved=true;consumedMoves.incrementAndGet()}
                            MotionEvent.ACTION_UP -> {if(began==down && moved)complete.incrementAndGet();began=-1;moved=false}
                            MotionEvent.ACTION_CANCEL -> {began=-1;moved=false}
                        }
                        return consumed
                    }
                }
                a.window.callback=observer
            }
            try {
                ready.writeText("R47_PHYSICAL_PEN_READY")
                // The owner writes three distinct lines using the real Supernote pen.
                // No touch/stylus event is injected while the witness is installed.
                until("Three actual consumed stylus strokes with real committed native ink required") {
                    complete.get()>=3 && WireCodec.decodeStrokes(strokes(a)).size>=3
                }
                SystemClock.sleep(1200)
                written=strokes(a)
            } finally {
                i.runOnMainSync {
                    check(a.window.callback===observer)
                    a.window.callback=original
                }
            }
            controls.saveAndBack()
        } finally {close(a)}
        assertArrayEquals("Original synthetic notebook bytes changed",bytes,file.readBytes())
        val reopened=open(file)
        try {
            assertArrayEquals("Committed native ink changed across reopen",written,strokes(reopened))
        } finally {close(reopened)}
        assertArrayEquals(bytes,file.readBytes())
        assertEquals(3,complete.get())
        assertEquals(3,paths(written).size)
        val precisionPage=open(file)
        val split=try {
            val result=erase(precisionPage,written,true)
            StudyDevicePaletteChecks(precisionPage).saveAndBack()
            result
        } finally {close(precisionPage)}
        assertArrayEquals(bytes,file.readBytes())
        val wholePage=open(file)
        val removed=try {
            assertArrayEquals(split,strokes(wholePage))
            val actions=StudyDevicePaletteChecks(wholePage)
            // A reopened page need not retain undo history. Erase one of the
            // four saved strokes and verify every other path directly.
            val result=erase(wholePage,split,false)
            actions.saveAndBack()
            result
        } finally {close(wholePage)}
        val last=open(file)
        try {assertArrayEquals(removed,strokes(last))} finally {close(last)}
        assertArrayEquals(bytes,file.readBytes())
        output.writeText(JSONObject()
            .put("erase_up_to_engine_barrier_ns", JSONObject()
                .put("precision", checkNotNull(eraseQueueNs["precision"]))
                .put("whole", checkNotNull(eraseQueueNs["whole"])))
            .put("move_dispatch_ns", JSONObject()
                .put("pen", org.json.JSONArray(penDispatch))
                .put("precision", org.json.JSONArray(precisionDispatch))
                .put("whole", org.json.JSONArray(wholeDispatch)))
            .put("precision_split_paths",paths(split).size)
            .put("remaining_whole_paths",paths(removed).size)
            .put("precision_wire_sha256",sha(split)).put("whole_wire_sha256",sha(removed))
            .put("exact_undo_redo_both",true).put("exact_erase_reopen_both",true).put("package",context.packageName)
            .put("complete_consumed_stylus_gestures",complete.get()).put("consumed_move_events",consumedMoves.get())
            .put("committed_strokes",WireCodec.decodeStrokes(written).size)
            .put("original_source_sha256",sha(bytes)).put("reopened_wire_sha256",sha(written))
            .put("source_preserved",true).put("exact_ink_reopen",true)
            .put("physical_panel_latency_measured",false).toString(2))
    }
}
