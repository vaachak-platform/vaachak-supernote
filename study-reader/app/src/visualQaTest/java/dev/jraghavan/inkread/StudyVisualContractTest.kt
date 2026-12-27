/* SPDX-License-Identifier: AGPL-3.0-only */
package dev.jraghavan.inkread

import android.content.Intent
import android.graphics.Color
import android.graphics.Rect
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.Button
import android.widget.TextView
import androidx.test.platform.app.InstrumentationRegistry
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.util.concurrent.ExecutorService
import java.util.concurrent.TimeUnit
import kotlin.math.abs

/** Independent assertions from SN-S02-UX V1 (not from the production routing enum).
 * The empty shell test runs before the seeded existing workflow suite. */
class StudyVisualContractTest {
    private val i=InstrumentationRegistry.getInstrumentation()
    private val context=i.targetContext
    private val destinations=listOf("Today" to "Home","Library" to "Library","Notes" to "Notebooks",
        "Tutor" to "Tutor","Practice" to "Practice","Settings" to "Settings")
    private fun isolate() = assertTrue("Wrong visual QA identity",StudyVisualCapture.enabled())
    private fun onUi(action:()->Unit) { i.runOnMainSync { action() }; i.waitForIdleSync() }
    private fun field(obj:Any,name:String)=obj.javaClass.getDeclaredField(name).apply { isAccessible=true }.get(obj)
    private fun until(message:String, done:()->Boolean) {
        val end=SystemClock.elapsedRealtime()+90_000
        while(SystemClock.elapsedRealtime()<end) { if(done())return;SystemClock.sleep(120) }
        fail(message)
    }
    private fun views(root:View):List<View> = listOf(root)+if(root is ViewGroup)
        (0 until root.childCount).flatMap { views(root.getChildAt(it)) } else emptyList()
    private fun nodes(root:AccessibilityNodeInfo):List<AccessibilityNodeInfo> = listOf(root)+
        (0 until root.childCount).flatMap { root.getChild(it)?.let(::nodes).orEmpty() }
    private fun clickVisible(value:String) {
        until("No visible, clickable actual control: $value") {
            val root=StudyQaAccessibility.activeRoot(i) ?: return@until false
            val all=nodes(root)
            try {
                check(root.packageName?.toString()==context.packageName)
                val matches=all.filter { it.text?.toString()==value && it.isVisibleToUser && it.isClickable && it.isEnabled }
                val node=matches.singleOrNull()
                node?.performAction(AccessibilityNodeInfo.ACTION_CLICK)==true
            } finally { all.forEach { it.recycle() } }
        }
        i.waitForIdleSync()
    }
    private fun ready(home:StudyHomeActivity,route:String) {
        until("Actual route did not become ready: $route") {
            var ok=false
            onUi { ok=field(home,"loaded")==true && field(home,"busy")==false && field(home,"page")==route }
            ok
        }
    }
    @Test fun r43EmptyShellContract() {
        isolate()
        StudyQaAccessibility.initialize(i)
        // Instrument runner is invoked in a fresh app before any learning/book fixtures.
        val store=StudyWorkspace.root(context)
        assertFalse("Visual shell must start before seeded workflows",File(store,"study-learning/v1.bin").exists())
        assertTrue(Books.list(context).isEmpty())
        val prefs=context.getSharedPreferences("study_ui",0)
        val prior=prefs.getString("text_preset",null);val oldExtra=prefs.getBoolean("extra_large",false)
        val home=i.startActivitySync(Intent(context,StudyHomeActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) as StudyHomeActivity
        val errors=mutableListOf<String>()
        try {
            ready(home,"Home")
            assertTrue("Expected actual A5X wide portrait shell",home.resources.configuration.screenWidthDp>=600)
            // Do not run the full visual matrix until genuine display pixels and an
            // accessibility-driven navigation transition have both been demonstrated.
            StudyVisualCapture.shot(home,"preflight-today",expectedText="Today")
            clickVisible("Library"); ready(home,"Library")
            StudyVisualCapture.shot(home,"preflight-library",expectedText="Library")
            val captureDir=File(context.filesDir,"r43-visual-captures")
            assertFalse("Distinct routes returned byte-identical screenshots",
                File(captureDir,"preflight-today.png").readBytes().contentEquals(File(captureDir,"preflight-library.png").readBytes()))
            clickVisible("Today"); ready(home,"Home")
            for ((preset,multiplier) in listOf("STANDARD" to 1.0f,"LARGE" to 1.1f,"EXTRA_LARGE" to 1.2f)) {
                onUi {
                    check(prefs.edit().putString("text_preset",preset).putBoolean("extra_large",preset=="EXTRA_LARGE").commit())
                    home.navigate("Home")
                }
                for ((label,route) in destinations) {
                    clickVisible(label); ready(home,route)
                    val id="empty-${preset.lowercase(java.util.Locale.ROOT).replace('_','-')}-${label.lowercase(java.util.Locale.ROOT)}"
                    val frameErrors=mutableListOf<String>()
                    val navMeasurements=JSONArray()
                    val layoutBounds=JSONArray()
                    onUi {
                        val all=views(home.window.decorView)
                        val rail=all.filterIsInstance<Button>().take(6)
                        if(rail.map { it.text.toString() }!=destinations.map {it.first}) frameErrors.add("wrong six-destination rail or order")
                        if(rail.filter{it.isSelected}.map{it.text.toString()}!=listOf(label)) frameErrors.add("wrong selected navigation")
                        val metrics=home.resources.displayMetrics
                        for (button in rail) {
                            val shown=Rect()
                            val fullyShown=button.getGlobalVisibleRect(shown) && shown.width()>=button.width && shown.height()>=button.height
                            val width=button.width/metrics.density; val height=button.height/metrics.density
                            val sp=button.textSize/metrics.scaledDensity
                            navMeasurements.put(JSONObject().put("label",button.text.toString()).put("width_dp",width.toDouble())
                                .put("height_dp",height.toDouble()).put("fully_visible",fullyShown).put("sp",sp.toDouble()).put("selected",button.isSelected))
                            if(width<55.99f || height<59.99f || !fullyShown) frameErrors.add("navigation clipped or below 56×60dp: ${button.text}")
                            if(abs(sp-20f*multiplier)>0.15f) frameErrors.add("wrong navigation typography: ${button.text}")
                            if(button.currentTextColor!=(if(button.isSelected) Color.WHITE else Color.BLACK)) frameErrors.add("non-monochrome selected state: ${button.text}")
                            if(button.compoundDrawablesRelative[0]==null) frameErrors.add("missing wide rail icon: ${button.text}")
                            if((0 until (button.layout?.lineCount ?: 0)).any{(button.layout?.getEllipsisCount(it) ?: 0)>0}) frameErrors.add("ellipsized rail text: ${button.text}")
                        }
                        val title=all.filterIsInstance<TextView>().firstOrNull { it !is Button && it.text.toString()=="Vaachak Study" }
                        val heading=all.filterIsInstance<TextView>().firstOrNull { it !is Button && it.text.toString()==label }
                        if(title==null || abs(title.textSize/metrics.scaledDensity-32f*multiplier)>0.15f) frameErrors.add("missing/wrong app title")
                        if(heading==null || abs(heading.textSize/metrics.scaledDensity-28f*multiplier)>0.15f) frameErrors.add("missing/wrong screen heading")
                        val layoutTag=when(label) {
                            "Today","Tutor","Practice"->"study-r46-paired"
                            "Settings"->"study-r46-settings-split"
                            else->null
                        }
                        if(layoutTag!=null) {
                            val group=views(home.body).filterIsInstance<ViewGroup>().singleOrNull {it.tag==layoutTag}
                            if(group==null || group.childCount!=2)frameErrors.add("missing actual two-pane $label hierarchy")
                            else {
                                for(index in 0..1) {
                                    val child=group.getChildAt(index)
                                    val loc=IntArray(2);child.getLocationOnScreen(loc)
                                    layoutBounds.put(JSONArray(listOf(loc[0],loc[1],loc[0]+child.width,loc[1]+child.height)))
                                    if(child.width<=0 || child.height<=0)frameErrors.add("unmeasured $label pane $index")
                                }
                                if(layoutBounds.getJSONArray(0).getInt(2)>layoutBounds.getJSONArray(1).getInt(0))frameErrors.add("overlapping $label panes")
                            }
                        }

                    }
                    errors.addAll(frameErrors.map{"$id: $it"})
                    StudyVisualCapture.shot(home,id,JSONObject().put("navigation",navMeasurements).put("violations",JSONArray(frameErrors)).put("layout_bounds",layoutBounds))
                }
            }
        } finally {
            onUi {
                check(prefs.edit().apply { if(prior==null) remove("text_preset") else putString("text_preset",prior) }
                    .putBoolean("extra_large",oldExtra).commit())
                home.finish()
            }
            until("Home closed"){home.isDestroyed}
        }
        assertTrue(errors.joinToString("\n"),errors.isEmpty())
    }

    /** Independent visual run on an actual original-byte synthetic notebook. */
    @Test fun r43NativeNotebookGeometry() {
        isolate()
        StudyQaAccessibility.initialize(i)
        val notebook=StudyNotebookStore(Books.dir(context),File(StudyWorkspace.root(context),"study-notebook-meta"))
            .create(StudyNotebookStore.Record("R43 visual notebook",null,null),2)
        // Give the synthetic edition a real title before the reader opens it.
        check(StudyWorkspace.prefs(context,"study_titles").edit()
            .putString(notebook.name,"R43 visual notebook").commit())
        val bytes=notebook.readBytes()
        val a=i.startActivitySync(Intent(context,ReaderActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            .putExtra(ReaderActivity.EXTRA_BOOK_PATH,notebook.absolutePath).putExtra(ReaderActivity.EXTRA_BOOK_ID,notebook.name)) as ReaderActivity
        val engine=field(a,"engine") as ExecutorService
        try {
            until("Native notebook not opened") {(field(a,"docHandle") as Long)!=0L}
            val checks=StudyDevicePaletteChecks(a)
            checks.exercise()
            val fixtureInk=checks.seedFixtureInk()
            checks.openMenu()
            checks.closeMenu()
            StudyVisualCapture.shot(a,"notebook-native-tools",requiredDescriptions=setOf("Pen","Eraser","Undo","Redo","Reader controls","Save & back"),liveFacts={checks.markedNotebookFacts(fixtureInk)},
                onRejectedRaster={checks.reopenPaletteAfterBlankRaster()})
            checks.saveAndBack()
        } finally {
            if(!a.isDestroyed) {
                if(!a.isFinishing)onUi {
                    (field(a,"bottomBar") as BottomBarController).dismissControls()
                    a.onBackPressed()
                }
                until("Reader closed"){a.isDestroyed}
                assertTrue(engine.awaitTermination(90,TimeUnit.SECONDS))
            }
        }
        assertArrayEquals("Synthetic notebook source changed",bytes,notebook.readBytes())
    }
}
