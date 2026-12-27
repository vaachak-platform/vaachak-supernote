/* SPDX-License-Identifier: AGPL-3.0-only */
package dev.jraghavan.inkread

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.ParcelFileDescriptor
import android.view.WindowManager
import android.graphics.Rect
import android.os.Build
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.Button
import android.widget.TextView
import androidx.test.platform.app.InstrumentationRegistry
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest

/** Only the freshly installed synthetic visual test application may write captures.
 * Screenshot pixels originate from Android's actual display, never from a mock layout.
 * The content window crop omits system clock, battery and navigation bars. */
internal object StudyVisualCapture {
    private val ALLOWED = Regex("org[.]vaachak[.]supernote[.]study[.]readerqa[.]r45visualqa[.]run[0-9a-f]{12}")
    private val PACKAGE get() = i.targetContext.packageName
    private val i get() = InstrumentationRegistry.getInstrumentation()
    fun enabled() = ALLOWED.matches(PACKAGE)
    // Only separate visual runs pause between successive known validation toasts;
    // the actual physical integration scenarios and coverage still execute every assertion.
    fun awaitTransientFeedback() {
        if(enabled()) {
            i.waitForIdleSync()
            SystemClock.sleep(5_000)
        }
    }
    private fun rect(r: Rect) = JSONArray(listOf(r.left, r.top, r.right, r.bottom))
    private fun tree(root: AccessibilityNodeInfo, rows: JSONArray) {
        if (root.isVisibleToUser) {
            val bounds = Rect().also { root.getBoundsInScreen(it) }
            rows.put(JSONObject().put("class",root.className?.toString().orEmpty())
                .put("text",root.text?.toString().orEmpty()).put("description",root.contentDescription?.toString().orEmpty())
                .put("clickable",root.isClickable).put("selected",root.isSelected).put("enabled",root.isEnabled)
                .put("bounds",rect(bounds)))
        }
        for (index in 0 until root.childCount) root.getChild(index)?.let { child ->
            try { tree(child,rows) } finally { child.recycle() }
        }
    }
    // Exercise the real scroll container after capture. Never adjust the saved raster.
    private fun verifyEdgeButtons(activity: Activity): JSONArray {
        val results = JSONArray()
        i.runOnMainSync {
            val partial = mutableListOf<Button>()
            fun collect(v: View) {
                if (v is Button && v.isShown && v.isEnabled) {
                    val r = Rect()
                    if (v.getGlobalVisibleRect(r) && (r.height() < v.height || r.width() < v.width)) partial.add(v)
                }
                if (v is ViewGroup) for (n in 0 until v.childCount) collect(v.getChildAt(n))
            }
            collect(activity.findViewById<View>(android.R.id.content))
            for (v in partial) {
                var ancestor = v.parent
                while (ancestor != null && ancestor !is android.widget.ScrollView) ancestor = ancestor.parent
                val scroller = checkNotNull(ancestor as? android.widget.ScrollView)
                val x = scroller.scrollX
                val y = scroller.scrollY
                try {
                    v.requestRectangleOnScreen(Rect(0,0,v.width,v.height),true)
                    val shown = Rect()
                    val d = v.resources.displayMetrics.density
                    check(v.isClickable && v.getGlobalVisibleRect(shown) &&
                        shown.height() == v.height && shown.width() == v.width &&
                        v.width >= 56f*d && v.height >= 60f*d) { "Unreachable action: ${v.text}" }
                    results.put(JSONObject().put("text",v.text.toString()).put("revealed",rect(shown)))
                } finally {
                    scroller.scrollTo(x,y)
                    check(scroller.scrollX == x && scroller.scrollY == y)
                }
            }
        }
        return results
    }
    private fun controls(v: View, rows: JSONArray) {
        if (v is TextView && v.isShown && v.width > 0 && v.height > 0) {
            val visible = Rect()
            if (v.getGlobalVisibleRect(visible)) {
                val loc=IntArray(2); v.getLocationOnScreen(loc)
                val actual=Rect(loc[0],loc[1],loc[0]+v.width,loc[1]+v.height)
                rows.put(JSONObject().put("class",v.javaClass.name).put("text",v.text.toString())
                    .put("button",v is Button).put("selected",v.isSelected).put("enabled",v.isEnabled)
                    .put("bounds",rect(actual)).put("visible_bounds",rect(visible))
                    .put("text_size_px",v.textSize.toDouble()).put("color",v.currentTextColor)
                    .put("ellipsized", (0 until (v.layout?.lineCount ?: 0)).any { (v.layout?.getEllipsisCount(it) ?: 0)>0 }))
            }
        }
        if(v is ViewGroup) for (n in 0 until v.childCount) controls(v.getChildAt(n),rows)
    }
    private data class Snapshot(val window: Int, val bounds: Rect, val activeBounds: Rect,
                                val nodes: JSONArray, val views: JSONArray) {
        val kind get() = if(activeBounds==bounds) "activity" else "dialog"
        fun identity() = "$window:$bounds:$activeBounds:$nodes:$views"
    }
    private var rejection = ""
    private fun reject(reason:String):Snapshot? {rejection=reason;return null}

    /** Scroll the actual updated label into the viewport after a Save transition,
     * not a stale accessibility node or hidden background form. No UI state injection. */
    private fun reveal(activity:Activity,text:String) {
        i.runOnMainSync {
            val content=activity.findViewById<View>(android.R.id.content)
            fun visit(v:View):Boolean {
                if(v is TextView&&v.isShown&&v.isAttachedToWindow&&v.text.toString()==text&&v.width>0&&v.height>0) {
                    val visible=Rect()
                    if(!v.getGlobalVisibleRect(visible)||visible.height()<v.height)
                        v.requestRectangleOnScreen(Rect(0,0,v.width,v.height),true)
                    return true
                }
                if(v is ViewGroup)for(index in 0 until v.childCount)if(visit(v.getChildAt(index)))return true
                return false
            }
            visit(content)
        }
    }

    /** A null, foreign or transitioning accessibility window is not evidence.
     * Verify fresh active root, package and actual view layout. Dialog geometry
     * comes from the active accessibility root, not the background Activity. */
    private fun snapshot(activity: Activity, expectedText: String?, requiredDescriptions: Set<String>): Snapshot? {
        val root=StudyQaAccessibility.activeRoot(i) ?: return reject("no unique active accessibility root for QA package")
        val nodes=JSONArray();val window=root.windowId;val activeBounds=Rect()
        try {
            if(root.packageName?.toString()!=PACKAGE)return reject("foreign active package=${root.packageName}")
            if(!root.refresh())return reject("active root could not refresh")
            root.getBoundsInScreen(activeBounds)
            tree(root,nodes)
        } finally {root.recycle()}
        if(nodes.length()==0)return reject("empty active accessibility tree")
        val entries=(0 until nodes.length()).map{nodes.getJSONObject(it)}
        val activeLabels=entries.map{it.optString("text").ifEmpty{it.optString("description")}}.filter{it.isNotEmpty()}.take(35)
        if(expectedText!=null&&entries.none{it.optString("text")==expectedText})
            return reject("active window $window $activeBounds lacks $expectedText; labels=$activeLabels")
        if(!entries.filter{it.optBoolean("enabled")}.map{it.optString("description")}.containsAll(requiredDescriptions))
            return reject("active window $window $activeBounds lacks $requiredDescriptions; labels=$activeLabels")
        var ready=false
        val bounds=Rect();val rows=JSONArray()
        var state=""
        i.runOnMainSync {
            if(!activity.isFinishing&&!activity.isDestroyed) {
                if(activity.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE != 0) {
                    state = "secure activity: capture prohibited"
                    return@runOnMainSync
                }
                val content=activity.findViewById<View>(android.R.id.content)
                state="attached=${content.isAttachedToWindow},shown=${content.isShown},width=${content.width},height=${content.height},layoutRequested=${content.isLayoutRequested},focus=${activity.hasWindowFocus()}"
                if(content.isAttachedToWindow&&content.isShown&&content.width>0&&content.height>0&&!content.isLayoutRequested) {
                    val loc=IntArray(2);content.getLocationOnScreen(loc)
                    bounds.set(loc[0],loc[1],loc[0]+content.width,loc[1]+content.height)
                    controls(content,rows);ready=true
                }
            }
        }
        if(!ready)return reject("activity content not ready: $state")
        if(activeBounds.isEmpty||!bounds.contains(activeBounds))return reject("active window outside content: $activeBounds / $bounds")
        if(expectedText!=null) {
            if(activeBounds!=bounds)return reject("still in dialog: $activeBounds; expected activity $bounds")
            if((0 until rows.length()).none{rows.getJSONObject(it).optString("text")==expectedText})
                return reject("expected label not actually visible in activity view tree: $expectedText")
        }
        rejection="window=$window active=$activeBounds; labels=$activeLabels"
        return Snapshot(window,bounds,activeBounds,nodes,rows)
    }

    /** Wait for an actual platform pre-draw if a layout is pending. Never force
     * measure/layout, call View.draw(), or ignore an unresolved request. */
    private fun awaitPendingTraversal(activity: Activity) {
        val latch = CountDownLatch(1)
        var observer: ViewTreeObserver? = null
        val listener = ViewTreeObserver.OnPreDrawListener { latch.countDown(); true }
        i.runOnMainSync {
            val content = activity.findViewById<View>(android.R.id.content)
            if (content.isAttachedToWindow && content.isShown && content.isLayoutRequested) {
                observer = content.viewTreeObserver
                observer?.addOnPreDrawListener(listener)
                content.postInvalidateOnAnimation()
            } else latch.countDown()
        }
        try { latch.await(1200, TimeUnit.MILLISECONDS) }
        finally {
            i.runOnMainSync {
                val registered = observer
                if (registered != null && registered.isAlive) registered.removeOnPreDrawListener(listener)
            }
        }
    }

    private fun rasterProblem(bitmap: Bitmap, bounds: Rect): String? {
        if (bounds.isEmpty || bounds.left < 0 || bounds.top < 0 ||
            bounds.right > bitmap.width || bounds.bottom > bitmap.height)
            return "bounds=$bounds bitmap=${bitmap.width}x${bitmap.height}"
        val row = IntArray(bounds.width())
        var dark = 0L
        var light = 0L
        var transparent = 0L
        for (y in bounds.top until bounds.bottom) {
            bitmap.getPixels(row, 0, row.size, bounds.left, y, row.size, 1)
            for (pixel in row) {
                if (android.graphics.Color.alpha(pixel) != 255) transparent++
                val level = (android.graphics.Color.red(pixel) + android.graphics.Color.green(pixel) + android.graphics.Color.blue(pixel)) / 3
                if (level <= 80) dark++
                if (level >= 175) light++
            }
        }
        val minimum = maxOf(1L, bounds.width().toLong() * bounds.height() / 10000L)
        return if(transparent==0L && dark>=minimum && light>=minimum)null
        else "bounds=$bounds dark=$dark light=$light nonopaque=$transparent minimum=$minimum"
    }

    /** Actual compositor captures only. Keep the original opacity and contrast
     * requirements for the full crop and active window. Log rejected raster counts. */
    private fun displayFrame(bounds: Rect, activeBounds: Rect, diagnostics:MutableSet<String>): Pair<Bitmap, String>? {
        val automation = i.uiAutomation
        fun inspect(frame:Bitmap?,backend:String):Pair<Bitmap,String>? {
            if(frame==null) { diagnostics.add("$backend returned no bitmap");return null }
            val problem=rasterProblem(frame,bounds) ?: rasterProblem(frame,activeBounds)
            if(problem==null)return frame to backend
            diagnostics.add("$backend rejected: $problem")
            frame.recycle()
            return null
        }
        val first=inspect(automation.takeScreenshot(),"ui-automation")
        if(first!=null)return first
        val second = try {
            ParcelFileDescriptor.AutoCloseInputStream(automation.executeShellCommand("screencap -p")).use {
                BitmapFactory.decodeStream(it)
            }
        } catch (e: Exception) { diagnostics.add("shell-screencap exception: ${e.javaClass.simpleName}");null }
        return inspect(second,"shell-screencap")
    }

    /** Digest the real content crop, in the same RGB byte order as the host PNG decoder. */
    private fun rgbDigest(bitmap: Bitmap, bounds: Rect): String {
        val digest=MessageDigest.getInstance("SHA-256")
        val row=IntArray(bounds.width())
        val rgb=ByteArray(row.size*3)
        for (y in bounds.top until bounds.bottom) {
            bitmap.getPixels(row,0,row.size,bounds.left,y,row.size,1)
            for (x in row.indices) {
                val pixel=row[x]
                rgb[3*x]=(pixel shr 16).toByte()
                rgb[3*x+1]=(pixel shr 8).toByte()
                rgb[3*x+2]=pixel.toByte()
            }
            digest.update(rgb)
        }
        return digest.digest().joinToString("") { "%02x".format(it.toInt() and 255) }
    }

    fun shot(activity: Activity, id: String, facts: JSONObject = JSONObject(), expectedText: String? = null,
             requiredDescriptions: Set<String> = emptySet(), liveFacts: (() -> JSONObject)? = null,
             onRejectedRaster: (() -> Unit)? = null) {
        if (!enabled()) return // original physical coverage execution is untouched
        check(enabled() && activity.packageName == PACKAGE)
        check(id.matches(Regex("[a-z0-9][a-z0-9-]{1,79}")))
        val started=SystemClock.elapsedRealtime()
        val deadline=started+90_000
        // Toasts are independent windows and can outlive the accessibility tree transition.
        // A quiet period plus two real pixel observations is stronger than tree stability alone.
        val quietMs=5_000L
        SystemClock.sleep(quietMs)
        val quietElapsed=SystemClock.elapsedRealtime()-started
        var previous:String?=null; var matches=0
        var chosen:Snapshot?=null; var bitmap:Bitmap?=null; var capturedFacts=facts; var captureBackend=""
        val diagnostics=linkedSetOf<String>()
        var rejectedCaptures=0
        var recoveryActions=0
        var unstablePairs=0
        var firstDigest="";var secondDigest="";var pairGapMs=0L
        var firstBackend="";var secondBackend=""
        val attemptLog=JSONArray()
        while (SystemClock.elapsedRealtime()<deadline) {
            i.waitForIdleSync()
            if(expectedText!=null)reveal(activity,expectedText)
            awaitPendingTraversal(activity)
            // Four observations over >=450ms; layout and accessibility must agree.
            val candidate=snapshot(activity,expectedText,requiredDescriptions)
            if(diagnostics.size>=8)diagnostics.remove(diagnostics.first())
            diagnostics.add(rejection)
            val identity=candidate?.identity()
            matches=if(identity!=null && identity==previous) matches+1 else if(identity!=null) 1 else 0
            previous=identity
            if(candidate!=null && matches>=4) {
                val measured=liveFacts?.invoke() ?: facts
                val capture=displayFrame(candidate.bounds, candidate.activeBounds, diagnostics)
                if(capture!=null) {
                    val (frame,backend)=capture
                    val first=rgbDigest(frame,candidate.bounds)
                    val sampled=SystemClock.elapsedRealtime()
                    frame.recycle()
                    SystemClock.sleep(1_250)
                    val between=snapshot(activity,expectedText,requiredDescriptions)
                    val gap=SystemClock.elapsedRealtime()-sampled
                    val repeat=if(between?.identity()==identity)
                        displayFrame(candidate.bounds,candidate.activeBounds,diagnostics) else null
                    if(repeat!=null) {
                        val (next,nextBackend)=repeat
                        val second=rgbDigest(next,candidate.bounds)
                        val after=snapshot(activity,expectedText,requiredDescriptions)
                        if(after?.identity()==identity && first==second) {
                            chosen=candidate;bitmap=next;capturedFacts=measured;captureBackend=nextBackend;firstBackend=backend
                            firstDigest=first;secondDigest=second;pairGapMs=gap;secondBackend=nextBackend
                            break
                        }
                        next.recycle()
                    }
                    unstablePairs++
                    attemptLog.put(JSONObject().put("kind","unstable-pair").put("elapsed_ms",SystemClock.elapsedRealtime()-started))
                } else {
                    rejectedCaptures++
                    attemptLog.put(JSONObject().put("kind","rejected-raster").put("elapsed_ms",SystemClock.elapsedRealtime()-started)
                        .put("details",JSONArray(diagnostics.toList())))
                    android.util.Log.w("StudyVisualCapture","$id attempt=$rejectedCaptures rejected: $diagnostics")
                    if(rejectedCaptures>=5)error("No usable physical screenshot for $id after $rejectedCaptures independent stable windows: $diagnostics; no visual evidence written; attempts=$attemptLog")
                    // One explicit native interaction, only for the notebook scenario. Reobserve
                    // the actual window after the normal repaint; never substitute a rendered View.
                    if(onRejectedRaster!=null && recoveryActions==0) {
                        onRejectedRaster()
                        recoveryActions++
                        attemptLog.put(JSONObject().put("kind","native-palette-reopen").put("elapsed_ms",SystemClock.elapsedRealtime()-started))
                        SystemClock.sleep(quietMs)
                    } else SystemClock.sleep(600)
                }
                matches=0;previous=null
            }
            SystemClock.sleep(150)
        }
        val stable=checkNotNull(chosen) { "No usable stable isolated application window for $id; rejectedCaptures=$rejectedCaptures (required text=$expectedText, descriptions=$requiredDescriptions); observations=$diagnostics; last=$rejection" }
        val display=checkNotNull(bitmap)
        val bounds=stable.bounds; val nodes=stable.nodes; val views=stable.views
        val screenWidth=display.width; val screenHeight=display.height
        check(bounds.left>=0 && bounds.top>=0 && bounds.right<=screenWidth && bounds.bottom<=screenHeight)
        val image=Bitmap.createBitmap(display,bounds.left,bounds.top,bounds.width(),bounds.height())
        val dir=File(i.targetContext.filesDir,"r43-visual-captures")
        check(dir.isDirectory || dir.mkdirs())
        val png=File(dir,"$id.png"); val json=File(dir,"$id.json")
        check(!png.exists() && !json.exists()) { "Duplicate visual frame: $id" }
        try {
            FileOutputStream(png).use { out ->
                check(image.compress(Bitmap.CompressFormat.PNG,100,out)); out.fd.sync()
            }
            val config=activity.resources.configuration
            val metrics=activity.resources.displayMetrics
            val data=JSONObject().put("id",id).put("package",PACKAGE).put("sdk",Build.VERSION.SDK_INT)
                .put("model",Build.MODEL).put("screen_width",screenWidth).put("screen_height",screenHeight)
                .put("crop",rect(bounds)).put("width",image.width).put("height",image.height)
                .put("density",metrics.density.toDouble()).put("scaled_density",metrics.scaledDensity.toDouble())
                .put("font_scale",config.fontScale.toDouble()).put("orientation",config.orientation)
                .put("locale",config.locales.toLanguageTags()).put("text_preset",i.targetContext.getSharedPreferences("study_ui",0).getString("text_preset","STANDARD"))
                .put("active_window_bounds",rect(stable.activeBounds)).put("active_window_kind",stable.kind)
                .put("capture_backend",captureBackend)
                .put("capture_stability",JSONObject().put("version",1).put("quiet_ms",quietElapsed)
                    .put("gap_ms",pairGapMs).put("first_rgb_sha256",firstDigest).put("second_rgb_sha256",secondDigest)
                    .put("first_backend",firstBackend).put("second_backend",secondBackend).put("unstable_pairs",unstablePairs)
                    .put("native_recovery_actions",recoveryActions).put("attempts",attemptLog))
                .put("nodes",nodes).put("views",views).put("facts",capturedFacts).put("stable_window_observations",4).put("rejected_capture_attempts",rejectedCaptures)
            if (activity is StudyHomeActivity && stable.kind == "activity")
                data.put("edge_actions",verifyEdgeButtons(activity))
            FileOutputStream(json).use { out -> out.write(data.toString(2).toByteArray(Charsets.UTF_8)); out.fd.sync() }
        } finally {
            if (image !== display) image.recycle()
            display.recycle()
        }
    }
}
