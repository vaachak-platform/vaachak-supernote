/* SPDX-License-Identifier: AGPL-3.0-only */
package dev.jraghavan.inkread

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.net.Uri
import android.os.Looper
import android.provider.Settings
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode
import org.robolectric.shadows.ShadowAlertDialog
import org.vaachak.study.core.ReaderEdition
import org.vaachak.study.core.ReaderSourceAnchor
import org.vaachak.study.core.vault.*
import java.io.ByteArrayInputStream
import java.io.File
import java.util.UUID
import java.util.concurrent.ExecutorService
import java.util.concurrent.TimeUnit

/**
 * Real production shell and learning UI in an isolated API 27 JVM. Real View/dialog actions,
 * actual private file+preferences writes and encrypted learning round trips. No native reader
 * launch, real firmware rendering, keystore hardware, or stylus claims are made here.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [27], qualifiers = "w1000dp-h1200dp")
@LooperMode(LooperMode.Mode.PAUSED)
class StudyR4HostUiTest {
    private val context get() = RuntimeEnvironment.getApplication()
    private var scope: StudyHostKeyStore? = null
    private var controller: ActivityController<StudyHomeActivity>? = null
    private val activity get() = requireNotNull(controller).get()
    private val store get() = LocalLearningStore(File(StudyWorkspace.root(context),"study-learning/v1.bin"),AndroidLearningKey)
    private val settings get() = context.getSharedPreferences("study_ui",0)

    @Before fun isolated() {
        assertEquals(27,android.os.Build.VERSION.SDK_INT)
        assertTrue("Robolectric sandbox must start without publications",Books.list(context).isEmpty())
        assertFalse("Robolectric sandbox must start without an existing learning snapshot",
            File(StudyWorkspace.root(context),"study-learning/v1.bin").exists())
        assertFalse(settings.getBoolean("credential_lock",false))
        scope=StudyHostKeyStore.install()
        assertNotNull(AndroidLearningKey.existing())
        Settings.Global.putInt(context.contentResolver,Settings.Global.BOOT_COUNT,1)
    }
    @After fun tearDown() {
        try { closeActivity() } finally { scope?.close();scope=null }
    }

    private fun openActivity() {
        check(controller==null)
        controller=Robolectric.buildActivity(StudyHomeActivity::class.java).create().start().resume().visible()
        settle()
        assertTrue("production workspace refresh failed",state("loaded") as Boolean)
    }
    private fun closeActivity() {
        controller?.let {
            settle()
            it.pause().stop().destroy()
            shadowOf(Looper.getMainLooper()).idle()
        }
        controller=null
    }

    // Read-only test synchronization with the real serial worker. Never inject UI state,
    // alter activity fields, skip callbacks, or substitute production persistence.
    private fun state(name:String):Any? = activity.javaClass.getDeclaredField(name).apply{isAccessible=true}.get(activity)
    private fun settle() {
        val executor=StudyHomeActivity::class.java.getDeclaredField("worker").apply{isAccessible=true}.get(null) as ExecutorService
        val deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(30)
        repeat(100) {
            val remaining=deadline-System.nanoTime()
            check(remaining>0){"Timed out waiting for actual Study worker"}
            executor.submit{}.get(remaining,TimeUnit.NANOSECONDS)
            shadowOf(Looper.getMainLooper()).idle()
            if(state("busy")==false) {
                executor.submit{}.get((deadline-System.nanoTime()).coerceAtLeast(1),TimeUnit.NANOSECONDS)
                shadowOf(Looper.getMainLooper()).idle()
                if(state("busy")==false)return
            }
        }
        error("Study worker never became idle")
    }
    private fun views(root:View):List<View> = listOf(root)+if(root is ViewGroup)
        (0 until root.childCount).flatMap{views(root.getChildAt(it))} else emptyList()
    private fun labels(root:View=activity.window.decorView) = views(root).filterIsInstance<TextView>().map{it.text.toString()}
    private fun has(text:String)=assertTrue("Missing actual UI text: $text; observed ${labels()}",labels().contains(text))
    private fun absent(text:String)=assertFalse("Unexpected UI text: $text",labels().contains(text))
    private fun button(text:String,root:View=activity.window.decorView):Button =
        views(root).filterIsInstance<Button>().firstOrNull{it.text.toString()==text}
            ?: error("Missing action $text; observed ${labels(root)}")
    private fun click(text:String,root:View=activity.window.decorView) {
        assertTrue(button(text,root).performClick());settle()
    }
    private fun dialog():AlertDialog = requireNotNull(ShadowAlertDialog.getLatestAlertDialog()).also{
        assertTrue("Expected active dialog",it.isShowing)
        val density=it.context.resources.displayMetrics.density
        val height=kotlin.math.ceil(60.0*density.toDouble()).toInt()
        val width=kotlin.math.ceil(56.0*density.toDouble()).toInt()
        for(which in listOf(AlertDialog.BUTTON_POSITIVE,AlertDialog.BUTTON_NEGATIVE,AlertDialog.BUTTON_NEUTRAL)) {
            val action=it.getButton(which) ?: continue
            if(action.visibility!=View.VISIBLE)continue
            assertTrue("Dialog ${action.text} minimum height",action.minHeight>=height && action.minimumHeight>=height)
            assertTrue("Dialog ${action.text} minimum width",action.minWidth>=width && action.minimumWidth>=width)
            assertTrue("Dialog ${action.text} text smaller than approved 20sp",action.textSize>=20f*action.resources.displayMetrics.scaledDensity-0.2f)
            action.measure(View.MeasureSpec.makeMeasureSpec(maxOf(width,action.width),View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.UNSPECIFIED))
            assertTrue("Actual measured dialog action height",action.measuredHeight>=height)
        }
    }
    private fun choose(label:String) {
        val d=dialog();val list=d.listView
        val index=(0 until list.adapter.count).single{list.adapter.getItem(it).toString()==label}
        val row=list.adapter.getView(index,null,list)
        val min=kotlin.math.ceil(60.0*row.resources.displayMetrics.density.toDouble()).toInt()
        assertTrue("Actual choice target minimum",row.minimumHeight>=min)
        assertTrue(list.performItemClick(row,index,list.adapter.getItemId(index)))
        settle()
    }
    private fun positive(label:String="Confirm") {
        val b=dialog().getButton(AlertDialog.BUTTON_POSITIVE)
        assertEquals(label,b.text.toString());assertTrue(b.performClick());settle()
    }
    private fun cancel() {
        assertTrue(dialog().getButton(AlertDialog.BUTTON_NEGATIVE).performClick());settle()
    }
    private fun form(vararg text:String) {
        val fields=views(dialog().window!!.decorView).filterIsInstance<EditText>()
        assertEquals(text.size,fields.size)
        fields.zip(text.toList()).forEach{(control,value)->control.setText(value)}
        positive("Save")
    }
    private fun dialogContains(text:String) {
        assertTrue("Missing dialog content $text",labels(dialog().window!!.decorView).any{it.contains(text)})
    }
    private fun pdf(title:String, pages:Int=2,author:String="Synthetic author"):File {
        val file=StudyFiles.admit(Books.dir(context),ByteArrayInputStream(StudyFiles.notebookPdf(pages)))
        Books.setMeta(context,file.name,title,author,pages)
        return file
    }
    private fun epub():File {
        val bytes=java.io.ByteArrayOutputStream().also{out->
            java.util.zip.ZipOutputStream(out).use{zip->
                listOf("mimetype" to "application/epub+zip","META-INF/container.xml" to "<container/>").forEach{(path,content)->
                    zip.putNextEntry(java.util.zip.ZipEntry(path));zip.write(content.toByteArray());zip.closeEntry()
                }
            }
        }.toByteArray()
        return StudyFiles.admit(Books.dir(context),ByteArrayInputStream(bytes)).also{
            Books.setMeta(context,it.name,"Zeta EPUB","Synthetic EPUB author",4)
        }
    }
    private fun notebook(source:File?,title:String):File =
        StudyNotebookStore(Books.dir(context),File(StudyWorkspace.root(context),"study-notebook-meta"))
            .create(StudyNotebookStore.Record(title,source?.name,source?.let{"pdf-page:1"}),2)
    private fun seedCards(source:File?=null) {
        store.learning {
            deck("Revision deck")
            val id=snapshot.decks.single().id
            val anchor=source?.let{ReaderSourceAnchor.Pdf(ReaderEdition("local",it.name,it.nameWithoutExtension),1,true)}
            card(id,CardDraft("Synthetic prompt","Synthetic answer",anchor),0)
        }
    }
    private fun seedQuestions(count:Int=2) {
        store.learning {
            repeat(count){question(QuestionDraft("Synthetic topic",QuestionType.SINGLE,"Question ${it+1}",
                QuestionChoices(listOf("Correct option","Wrong option"),setOf(0)),"Explanation ${it+1}"))}
        }
    }
    private fun seedTutor():TutorRef {
        val questions=store.read().questions
        return store.tutor {
            val subject=subject("Synthetic curriculum")
            val obj=TutorObjective(UUID.randomUUID(),"Review objective")
            val ref=topic(TutorTopic(subject.id,"Synthetic learning topic",0,
                TutorTopicLinks(emptyList(),listOf(obj),questions.map{it.ref()})))
            lesson(TutorLesson(ref,listOf(TutorBlock(TutorBlockKind.EXPLANATION,obj.id,"Synthetic explanation"))))
            ref
        }
    }
    private fun details(title:String) {
        val heading=views(activity.body).filterIsInstance<TextView>().first{it.text.toString()==title}
        val card=heading.parent as View
        click("Details",card)
    }
    private fun checkReaderIntent(file:File) {
        val launched=shadowOf(activity).nextStartedActivityForResult
        assertNotNull(launched)
        assertEquals(ReaderActivity::class.java.name,launched.intent.component?.className)
        assertEquals(file.absolutePath,launched.intent.getStringExtra(ReaderActivity.EXTRA_BOOK_PATH))
        assertEquals(file.name,launched.intent.getStringExtra(ReaderActivity.EXTRA_BOOK_ID))
    }

    @Test fun emptyWorkspaceNavigationAndSettingsPersistence() {
        openActivity()
        has("No publication opened yet.");has("No notebooks yet.")
        click("Browse library");has("0 publications");has("No matching items. Import or change the search and filters.")
        click("Manage collections");has("Collections organize references only; they never move or delete publications or handwriting.")
        activity.onBackPressed();settle();has("0 publications")
        click("Notes");has("0 notebooks")
        click("Practice");click("Review due cards");has("Decks and flashcards")
        click("Quick practice");choose("All topics");has("Decks and flashcards")
        click("Results and mistakes");has("No completed practice rounds yet.")
        click("Tutor");click("Coverage, recall and understanding");has("No topic evidence yet. Add a curriculum and complete authored activities.")
        click("Settings")
        click("Typography: Standard");choose("Large")
        assertEquals("LARGE",settings.getString("text_preset",null))
        click("Typography: Large");choose("Extra Large")
        assertTrue(settings.getBoolean("extra_large",false))
        click("Typography: Extra Large");choose("Standard")
        assertFalse(settings.getBoolean("extra_large",true))
        click("Data & privacy");has("Enable device-credential workspace lock")
        click("Recovery");has("Export encrypted workspace content")
        click("About");has("About Vaachak Study")
        activity.onBackPressed();settle();has("Continue reading")
        closeActivity();openActivity();click("Settings");has("Typography: Standard")
    }

    /** Exercise the production backup passphrase control through Settings, a genuine
     * confirmation and the framework activity result. Cancel every synthetic operation. */
    @Test fun r44DialogGeometryPresetsAndCancel() {
        openActivity()
        click("Settings")
        for((preset,scale) in listOf("Standard" to 1f,"Large" to 1.1f,"Extra Large" to 1.2f)) {
            val typography=labels().single { it.startsWith("Typography: ") }
            click(typography);choose(preset)
            var confirmed=0
            activity.confirm("Synthetic confirmation") { confirmed++ }
            val d=dialog()
            val action=d.getButton(AlertDialog.BUTTON_POSITIVE)
            assertEquals(20f*scale*action.resources.displayMetrics.scaledDensity,action.textSize,0.2f)
            cancel()
            assertEquals(0,confirmed)
            activity.confirm("Synthetic confirmation") { confirmed++ }
            positive()
            assertEquals(1,confirmed)
        }
        click("Typography: Extra Large");choose("Standard")
    }

    @Test fun backupPassphraseFieldsMeetMinimumAndCancelSafely() {
        val publication=pdf("Synthetic backup source")
        val original=publication.readBytes()
        seedCards(publication)
        val snapshot=File(StudyWorkspace.root(context),"study-learning/v1.bin")
        val snapshotBefore=snapshot.readBytes()
        val fixture=File(context.cacheDir,"r4311-cancelled-backup.bin").apply { writeText("Original synthetic fixture") }
        val fixtureBefore=fixture.readBytes()
        openActivity()
        click("Settings");click("Recovery")

        for ((action,export) in listOf(
            "Export encrypted workspace content" to true,
            "Restore encrypted workspace content" to false,
            "Export protected learning backup" to true,
            "Restore protected learning backup" to false
        )) {
            click(action);positive()
            val picker=shadowOf(activity).nextStartedActivityForResult
            assertEquals(if(export) Intent.ACTION_CREATE_DOCUMENT else Intent.ACTION_OPEN_DOCUMENT,picker.intent.action)
            assertEquals("application/octet-stream",picker.intent.type)
            assertTrue(picker.intent.hasCategory(Intent.CATEGORY_OPENABLE))
            assertTrue(picker.intent.getBooleanExtra(Intent.EXTRA_LOCAL_ONLY,false))
            shadowOf(activity).receiveResult(picker.intent,Activity.RESULT_OK,Intent().setData(Uri.fromFile(fixture)))
            settle()
            val d=dialog()
            val window=requireNotNull(d.window)
            assertTrue("Backup dialog must be secure",
                window.attributes.flags and android.view.WindowManager.LayoutParams.FLAG_SECURE != 0)
            assertEquals(if(export) "Export" else "Restore",d.getButton(AlertDialog.BUTTON_POSITIVE).text.toString())
            val fields=views(window.decorView).filterIsInstance<EditText>()
            assertEquals(if(export) 2 else 1,fields.size)
            assertEquals(if(export) listOf("Passphrase (12–128 characters)","Confirm passphrase")
                else listOf("Passphrase (12–128 characters)"),fields.map { it.hint.toString() })
            for (control in fields) {
                val expected=kotlin.math.ceil(60.0*control.resources.displayMetrics.density.toDouble()).toInt()
                assertTrue("Actual password field minimum height: ${control.minHeight} < $expected px",control.minHeight>=expected)
                assertTrue("Actual password view minimum height: ${control.minimumHeight} < $expected px",control.minimumHeight>=expected)
                val width=maxOf(control.width,kotlin.math.ceil(320.0*control.resources.displayMetrics.density.toDouble()).toInt())
                control.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.UNSPECIFIED))
                assertTrue("Measured password height: ${control.measuredHeight} < $expected px",control.measuredHeight>=expected)
                assertFalse("Passphrase must not be saved in view state",control.isSaveEnabled)
                assertEquals(android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD,
                    control.inputType and android.text.InputType.TYPE_MASK_VARIATION)
                assertTrue(control.transformationMethod is android.text.method.PasswordTransformationMethod)
                control.setText("x".repeat(129))
                assertEquals(128,control.text.length)
                control.setText("synthetic-cancel-only")
            }
            cancel()
            assertFalse("Cancelled backup dialog must be dismissed",d.isShowing)
            assertTrue("Dismissal clears synthetic password fields",fields.all { it.text.isEmpty() })
            assertArrayEquals(fixtureBefore,fixture.readBytes())
            assertArrayEquals(snapshotBefore,snapshot.readBytes())
            assertArrayEquals(original,publication.readBytes())
        }
        has("Export encrypted workspace content")
        StudyFiles.verifyEdition(publication)
    }

    @Test fun r46AdaptiveDashboardAndCoverFallback() {
        val original=pdf("Layout publication")
        val bytes=original.readBytes()
        openActivity()
        for(route in listOf("Today","Tutor","Practice")) {
            click(route)
            val row=views(activity.body).single { it.tag=="study-r46-paired" } as ViewGroup
            assertEquals(2,row.childCount)
            assertEquals(1f,(row.getChildAt(0).layoutParams as android.widget.LinearLayout.LayoutParams).weight,0f)
            assertEquals(1f,(row.getChildAt(1).layoutParams as android.widget.LinearLayout.LayoutParams).weight,0f)
        }
        click("Library")
        val slot=views(activity.body).single {it.tag=="study-r46-cover"} as android.widget.FrameLayout
        assertEquals(1,slot.childCount)
        val fallback=slot.getChildAt(0) as TextView
        assertEquals("PDF",fallback.text.toString())
        val cover=android.graphics.Bitmap.createBitmap(8,8,android.graphics.Bitmap.Config.ARGB_8888)
        activity.showCachedCover(slot,fallback,cover)
        assertNull(fallback.parent)
        assertEquals(1,slot.childCount)
        val displayed=slot.getChildAt(0) as android.widget.ImageView
        assertEquals(View.VISIBLE,displayed.visibility)
        assertSame(cover,(displayed.drawable as android.graphics.drawable.BitmapDrawable).bitmap)
        val late=android.graphics.Bitmap.createBitmap(8,8,android.graphics.Bitmap.Config.ARGB_8888)
        activity.showCachedCover(slot,fallback,late)
        assertTrue(late.isRecycled)
        assertSame(displayed,slot.getChildAt(0))
        details("Layout publication")
        absent("Edition: ${original.name}")
        click("Edition details");dialogContains(original.name);positive("Close")
        assertArrayEquals(bytes,original.readBytes());StudyFiles.verifyEdition(original)
        click("Settings");assertTrue(views(activity.body).any {it.tag=="study-r46-settings-split"})
        click("Recovery");assertTrue(button("Recovery").isSelected)
        has("Export encrypted workspace content")
    }
    @Test @Config(qualifiers="w400dp-h800dp")
    fun r46NarrowSettingsAndDashboardRetainActions() {
        openActivity();assertFalse(views(activity.body).any { it.tag=="study-r46-paired" })
        has("Continue reading");has("Recent notebooks")
        click("Settings")
        assertFalse(views(activity.body).any {it.tag=="study-r46-settings-split"})
        click("Section: Appearance");choose("Data & privacy");has("Enable device-credential workspace lock")
        click("Section: Data & privacy");choose("Recovery");has("Export encrypted workspace content")
        click("Section: Recovery");choose("About");has("About Vaachak Study")
    }

    @Test fun wideCatalogSearchPaginationMetadataAndSourceLaunch() {
        val first=pdf("Alpha PDF",1)
        val original=first.readBytes()
        for(i in 2..13)pdf("Publication ${i.toString().padStart(2,'0')}",i)
        val electronic=epub()
        Books.setPage(context,first.name,0);Books.setProgress(context,first.name,37)
        openActivity();click("Library");has("14 publications");has("Showing 1–12 of 14")
        click("Next 12");has("Showing 13–14 of 14")
        click("Previous 12");has("Showing 1–12 of 14")
        click("Format: All");choose("EPUB");has("1 publication")
        details("Zeta EPUB");click("Inspect saved layout ink");dialogContains("No saved page files found.")
        assertTrue(dialog().getButton(AlertDialog.BUTTON_POSITIVE).performClick());settle()
        click("Back to Library");click("Format: EPUB");choose("All")
        click("Search");form("Alpha");has("1 publication")
        click("Clear search");click("Search");form("Synthetic author");has("13 publications")
        click("Clear search");click("Sort: Title");has("Sort: Recently opened")
        click("View: Grid");has("View: List")
        click("Search");form("Alpha");details("Alpha PDF");has("Page 1 of 1 · 37%")
        click("Edit title and author");form("","Ignored");has("Alpha PDF")
        click("Edit title and author");form("Renamed PDF","Edited author");has("Renamed PDF");has("Edited author")
        click("Edit title and author");form("Renamed PDF","");has("Synthetic author")
        click("Read");checkReaderIntent(first)
        assertArrayEquals(original,first.readBytes());StudyFiles.verifyEdition(first);StudyFiles.verifyEdition(electronic)
    }

    @Test @Config(qualifiers="w400dp-h800dp")
    fun narrowCatalogAndNotebookLinkAndImmutableRename() {
        val source=pdf("Source PDF")
        val linked=notebook(source,"Linked notes")
        val original=linked.readBytes()
        val missingId="a".repeat(64)+".pdf"
        StudyNotebookStore(Books.dir(context),File(StudyWorkspace.root(context),"study-notebook-meta"))
            .create(StudyNotebookStore.Record("Missing source notes",missingId,"pdf-page:0"),1)
        openActivity();click("Notes");has("2 notebooks")
        details("Linked notes");has("Return to Source PDF")
        click("Rename");form("Renamed notes");has("Renamed notes")
        click("Return to Source PDF");checkReaderIntent(source)
        click("Back to Notes");details("Missing source notes");has("Linked publication unavailable")
        assertArrayEquals(original,linked.readBytes())
        val meta=StudyNotebookStore(Books.dir(context),File(StudyWorkspace.root(context),"study-notebook-meta")).read(linked.name)!!
        assertEquals("Renamed notes",meta.title);assertEquals(source.name,meta.sourceId);assertEquals("pdf-page:1",meta.target)
    }

    @Test fun linkedPublicationDetailsAndSourceNavigation() {
        val source=pdf("Linked publication")
        val note=notebook(source,"Linked notebook")
        val bytes=source.readBytes();val inkSafe=note.readBytes()
        seedCards(source)
        openActivity();click("Library");details("Linked publication")
        has("1 linked card");has("Linked notebook")
        click("Linked notebook");checkReaderIntent(note)
        click("Open flashcards");has("Deck: Revision deck")
        click("Library");details("Linked publication")
        click("New linked notebook");form("Invalid notebook","0")
        assertEquals(1,Books.list(context).count{it.name.startsWith("notebook-")})
        assertArrayEquals(bytes,source.readBytes());assertArrayEquals(inkSafe,note.readBytes())
    }

    @Test fun collectionCreateDuplicateRenameMembershipAndFilter() {
        val file=pdf("Collection PDF")
        val bytes=file.readBytes()
        pdf("Other PDF",3)
        openActivity();click("Library");details("Collection PDF");click("Collection membership")
        click("Back to Library");click("Manage collections")
        click("Create collection");form("Reading list");has("Reading list");has("0 available publications")
        click("Create collection");form("READING LIST")
        val prefs=StudyWorkspace.prefs(context,"study_collections_v1")
        assertEquals(1,prefs.all.keys.count{it.startsWith("name.")})
        click("Rename collection");form("Revised list");has("Revised list")
        click("Browse collection");has("0 publications");has("Collection: Revised list")
        click("Collection: Revised list");choose("All publications")
        details("Collection PDF");click("Collection membership");choose("Revised list");positive()
        val id=prefs.all.keys.single{it.startsWith("name.")}.removePrefix("name.")
        assertEquals(setOf(file.name),prefs.getStringSet("members.$id",emptySet()))
        click("Back to Library");click("Collection: All publications");choose("Revised list")
        has("1 publication");has("Collection PDF");absent("Other PDF")
        click("Collection: Revised list");choose("All publications")
        click("Today");click("Collection: Revised list")
        has("1 publication");has("Collection PDF");absent("Other PDF")
        details("Collection PDF");click("Collection membership");choose("Revised list");positive()
        assertEquals(emptySet<String>(),prefs.getStringSet("members.$id",emptySet()))
        click("Back to Library");has("0 publications")
        click("Manage collections");click("Delete collection");cancel();has("Revised list")
        click("Delete collection");positive()
        assertFalse(prefs.contains("name.$id"));assertFalse(prefs.contains("members.$id"))
        click("Back to Library");has("Collection: All publications");has("2 publications")
        assertArrayEquals(bytes,file.readBytes());StudyFiles.verifyEdition(file)
    }

    @Test fun populatedTodayAndFlashcardReviewPersisted() {
        val source=pdf("Study source")
        Books.pushRecent(context,source.name,source.absolutePath)
        Books.setProgress(context,source.name,50)
        notebook(source,"Recent notebook")
        seedCards(source)
        store.tutor{preferences(TutorPreferences(null,"Synthetic goal","English",
            TutorStudySettings(TutorLevel.BEGINNER,TutorPace.STANDARD,TutorDepth.STANDARD,30,TutorHints.GUIDED)))}
        openActivity();has("Study source");has("Synthetic goal");has("30 minutes per day");has("Recent notebook")
        click("1 due card");click("Review all due cards");has("Synthetic prompt");absent("Synthetic answer")
        click("Reveal answer");has("Synthetic answer")
        val rate=views(activity.body).filterIsInstance<Button>().single{it.text.toString().startsWith("Good · ")}
        assertTrue(rate.text.toString().substringAfter(" · ").isNotBlank())
        assertTrue(rate.performClick());settle();has("Review complete")
        click("Done")
        val card=store.read().cards.single().content as LearningCard
        assertTrue(card.schedule.dueAt>System.currentTimeMillis())
        assertNotNull(card.draft.source)
        assertTrue(File(StudyWorkspace.root(context),"study-learning/v1.bin").isFile)
    }

    @Test fun practiceInvalidCountSavedSessionAndImmutableResults() {
        seedQuestions(1)
        openActivity();click("Practice");click("Quick practice");choose("All topics");form("0")
        has("Quick practice");assertTrue(store.read().pendingPractice().isEmpty())
        click("Quick practice");choose("All topics");form("1")
        has("Question 1");click("Wrong option");click("Save & leave")
        cancel();has("Question 1")
        click("Save & leave");positive();assertTrue(activity.isFinishing)
        closeActivity();openActivity();has("Question 1")
        assertTrue(button("Wrong option").isSelected)
        click("Check answer");has("Incorrect");has("Answer: Correct option");click("Save practice result")
        assertTrue(store.read().pendingPractice().isEmpty())
        // Reach frozen attempts from the original Question bank history entry,
        // not just the separate Results route. Check both history and authored bank.
        val completedFile=File(StudyWorkspace.root(context),"study-learning/v1.bin")
        val completed=completedFile.readBytes()
        click("Practice");click("Question bank");has("Question 1")
        click("Practice history");has("0 / 1 correct");has("Review answers")
        click("Review answers");has("Your answer: Wrong option");has("Correct answer: Correct option");has("Explanation 1")
        click("Back to results");has("0 / 1 correct")
        click("Practice");click("Question bank");click("Practice history")
        click("Hide attempt history");has("Question 1");absent("0 / 1 correct")
        assertArrayEquals("Read-only history navigation must not rewrite the saved attempt",completed,completedFile.readBytes())
        assertEquals(1,store.read().attempts.size)
        activity.navigate("Results");settle();has("0 / 1 correct")
        click("Review answers");has("Your answer: Wrong option");has("Correct answer: Correct option");has("Explanation 1")
        click("Retry missed questions");has("Question 1");click("Discard unfinished round");positive()
        assertTrue(store.read().pendingPractice().isEmpty());assertEquals(1,store.read().attempts.size)
    }

    @Test fun examPenaltyNavigatorSaveResumeAndFrozenScore() {
        seedQuestions(2)
        openActivity();click("Practice");click("Exam setup and history");click("Start timed exam")
        choose("All topics");form("2","0");assertNull(store.read().activeExam())
        click("Start timed exam");choose("All topics");form("2","20");choose("0.5 points")
        dialogContains("incorrect −0.5");positive()
        has("1 · Unanswered");click("Wrong option");has("1 · Answered")
        click("Flag question");has("1 · Answered · flagged")
        click("Jump to question");choose("2 · Unanswered");has("Exam 2 / 2")
        click("Correct option");click("Save & leave");positive();assertTrue(activity.isFinishing)
        closeActivity();openActivity();has("Exam 2 / 2");assertTrue(button("Correct option").isSelected)
        click("Submit exam");dialogContains("2 answered and 0 unanswered");positive()
        assertNull(store.read().activeExam())
        val header=store.read().examHeaders().single()
        assertEquals(2,(header.content as ExamHeader).rules.penalty)
        assertEquals(ExamEnd.SUBMITTED,(header.content as ExamHeader).end)
        activity.navigate("Exams");settle()
        has("1/2 correct · 0.5 points");has("1 correct · 1 incorrect · 0 unanswered")
        click("Review answers");has("Your answer: Wrong option");has("Correct answer: Correct option")
        has("Synthetic topic · 1/2 correct");click("Back to exams")
    }

    @Test fun tutorPreferencesEvidenceDiagnosticAndSavedLesson() {
        seedQuestions(1);seedCards()
        seedTutor()
        openActivity();click("Tutor");click("Learning preferences")
        form("Review daily","English","30","");choose("Standard");choose("Detailed");choose("Beginner");choose("Guided")
        val pref=store.read().tutorEntries().single{it.content is TutorPreferences}.content as TutorPreferences
        assertEquals(TutorHints.GUIDED,pref.hints)
        has("Synthetic learning topic · Lesson available")
        click("Open topic: Synthetic learning topic");has("Synthetic learning topic")
        click("Back to Tutor");click("Open curriculum");click("Start lesson");has("Synthetic explanation")
        click("Save & leave");positive();assertTrue(activity.isFinishing)
        closeActivity();openActivity();has("Synthetic explanation")
        click("Discard lesson progress");positive()
        activity.navigate("Curriculum");settle();click("Start diagnostic");dialogContains("1 mapped authored question?");positive()
        click("Correct option");click("Submit diagnostic");positive()
        activity.navigate("Evidence");settle()
        has("Synthetic learning topic");has("Understanding: 100%")
        activity.navigate("Diagnostic history");settle();click("Synthetic learning topic · 1/1 correct")
        has("Your answer: Correct option");has("Correct: Correct option")
        val retained=store.read().entries.filterNot{it.content is TutorPreferences}.associate{it.id to it.revision}
        click("Back to history");click("Back to Tutor");click("Reset learning preferences");cancel()
        assertTrue(store.read().tutorEntries().any{it.content is TutorPreferences})
        click("Reset learning preferences");positive()
        assertFalse(store.read().tutorEntries().any{it.content is TutorPreferences})
        assertEquals(retained,store.read().entries.associate{it.id to it.revision})
    }

    @Test fun plannerPreviewOrderPersistAndTodaySummary() {
        seedQuestions(2);seedCards();seedTutor()
        openActivity();click("Tutor");click("Daily learning plan");click("Preview plan");form("30")
        val before=labels(activity.body).filter{it.matches(Regex("[1-9][0-9]*\\. .+"))}
        assertTrue("Need two genuine planner tasks",before.size>=2)
        click("Move task 2 up")
        val after=labels(activity.body).filter{it.matches(Regex("[1-9][0-9]*\\. .+"))}
        assertEquals(before[1].substringAfter(". "),after[0].substringAfter(". "))
        assertEquals(before[0].substringAfter(". "),after[1].substringAfter(". "))
        click("Accept this plan");positive()
        assertEquals(1,tutorPlans(store.read()).size)
        click("Today");assertTrue(labels().any{it.contains("tasks completed")})
    }

    @Test fun importPreviewCancelThenConfirmCardsAndQuestions() {
        seedCards()
        openActivity();click("Practice");click("Decks and flashcards")
        val cards=File(context.cacheDir,"r4-synthetic-cards.json").apply{writeText("""[{"front":"Imported front","back":"Imported back"}]""")}
        fun deliver(file:File) {
            val picker=shadowOf(activity).nextStartedActivityForResult
            assertEquals(Intent.ACTION_OPEN_DOCUMENT,picker.intent.action)
            shadowOf(activity).receiveResult(picker.intent,Activity.RESULT_OK,Intent().setData(Uri.fromFile(file)))
            settle()
        }
        click("Import cards (JSON)");deliver(cards);dialogContains("Validated 1 card. Preview");cancel()
        assertEquals(1,store.read().cards.size)
        click("Import cards (JSON)");deliver(cards);positive();assertEquals(2,store.read().cards.size)
        click("Practice");click("Question bank")
        val questions=File(context.cacheDir,"r4-synthetic-questions.json").apply{writeText("""[{"topic":"Topic","type":"single","prompt":"Imported question","options":["A","B"],"correct":[0],"explain":"Why A"}]""")}
        click("Import questions (JSON)");deliver(questions);dialogContains("Validated 1 question. Preview");positive()
        assertEquals("Imported question",(store.read().questions.single().content as QuestionDraft).prompt)
    }
    @Test fun r49ExactRelinkAndNoReplacementOfOriginal() {
        val bytes=StudyFiles.notebookPdf(71)
        val id=StudyFiles.hashStream(ByteArrayInputStream(bytes))+".pdf"
        val note=StudyNotebookStore(Books.dir(context),File(StudyWorkspace.root(context),"study-notebook-meta"))
            .create(StudyNotebookStore.Record("Missing exact source",id,"pdf-page:0"),1)
        val notebookBytes=note.readBytes()
        val right=File(context.cacheDir,"right.pdf").apply{writeBytes(bytes)}
        val wrong=File(context.cacheDir,"wrong.pdf").apply{writeBytes(StudyFiles.notebookPdf(72))}
        openActivity();click("Notes");details("Missing exact source");has("Linked publication unavailable")
        fun pick(file:File?,result:Int) {
            click("Restore original publication")
            val intent=shadowOf(activity).nextStartedActivityForResult.intent
            assertEquals(Intent.ACTION_OPEN_DOCUMENT,intent.action)
            shadowOf(activity).receiveResult(intent,result,file?.let{Intent().setData(Uri.fromFile(it))} ?: Intent())
            settle()
        }
        pick(null,Activity.RESULT_CANCELED)
        pick(wrong,Activity.RESULT_OK)
        assertFalse(File(Books.dir(context),id).exists())
        assertEquals(setOf(note.name),Books.list(context).map{it.name}.toSet())
        store.learning {
            deck("Missing source deck")
            val deckId=snapshot.decks.single().id
            card(deckId,CardDraft("Missing source card","Answer",ReaderSourceAnchor.Pdf(
                ReaderEdition("local",id,id.removeSuffix(".pdf")),0,true)),0)
        }
        activity.refresh();settle();click("Practice");click("Decks and flashcards")
        has("Source publication unavailable")
        pick(right,Activity.RESULT_OK)
        click("Notes");details("Missing exact source")
        val restored=File(Books.dir(context),id)
        assertArrayEquals(bytes,restored.readBytes())
        assertArrayEquals(notebookBytes,note.readBytes())
        val record=StudyNotebookStore(Books.dir(context),File(StudyWorkspace.root(context),"study-notebook-meta")).read(note.name)!!
        assertEquals(id,record.sourceId);assertEquals("pdf-page:0",record.target)
        assertTrue(labels().any{it.startsWith("Return to ")})
    }

    @Test fun r49EditedQuestionAndRevisedCardRequireExplicitReview() {
        seedCards()
        store.learning { question(QuestionDraft("Editor topic",QuestionType.MULTIPLE,"Editor question",
            QuestionChoices(listOf("A","B","C"),setOf(0,2)),"Explanation")) }
        openActivity();click("Practice");click("Question bank");click("Edit question");choose("Multiple choice")
        form("Editor topic","Editor question","B\nC\nA","Explanation")
        assertFalse(dialog().listView.isItemChecked(0))
        assertTrue(dialog().listView.isItemChecked(1));assertTrue(dialog().listView.isItemChecked(2))
        positive()
        assertEquals(setOf(1,2),(store.read().questions.single().content as QuestionDraft).correct)
        click("Practice");click("Decks and flashcards");click("Review due in this deck");click("Reveal answer")
        val existing=store.read().cards.single();val previousCard=existing.content as LearningCard
        store.learning { card(previousCard.deck,CardDraft("Revised prompt","Revised answer",previousCard.draft.source),System.currentTimeMillis(),existing) }
        activity.refresh();settle()
        has("A queued card changed or is no longer due. Finish this review and start a fresh one.")
        absent("Revised answer");assertTrue(store.read().reviews.isEmpty())
        click("Finish review");click("Review due in this deck");has("Revised prompt");absent("Revised answer")
        click("Reveal answer");has("Revised answer")
    }

    @Test fun r410SelectionRoutesAndSettings() {
        val book = pdf("R410 source",71)
        val original = book.readBytes()
        val location = "pdf-glyph-v1:0:0:2:abc"
        val anchor = ReaderSourceAnchor.Pdf(ReaderEdition("local",book.name,book.nameWithoutExtension),0,true,location)
        store.tutor {
            val subject = subject("R410 curriculum")
            topic(TutorTopic(subject.id,"R410 linked topic",0,TutorTopicLinks(emptyList(),listOf(TutorObjective(UUID.randomUUID(),"Read")),emptyList()),anchor))
        }
        openActivity()
        fun handoff(destination:String) {
            click("Library")
            val read = views(activity.body).filterIsInstance<Button>().first { it.text.toString()=="Read" }
            assertTrue(read.performClick())
            val launch=shadowOf(activity).nextStartedActivityForResult.intent
            shadowOf(activity).receiveResult(launch,Activity.RESULT_OK,Intent()
                .putExtra(StudyExcerpt.TEXT,"abc").putExtra(StudyExcerpt.EDITION,book.name)
                .putExtra(StudyExcerpt.LOCATION,location).putExtra(StudyR410Routes.EXTRA,destination))
            settle()
        }
        handoff("NOTEBOOK");has("Note from reader selection")
        click("Create linked notebook from selection");form("", "2")
        click("Create linked notebook from selection");form("R410 note","2");cancel()
        assertEquals(setOf(book.name),Books.list(context).map{it.name}.toSet())
        click("Create linked notebook from selection");form("R410 note","2");positive()
        val note=Books.list(context).single{it.name.startsWith("notebook-")}
        val record=StudyNotebookStore(Books.dir(context),File(StudyWorkspace.root(context),"study-notebook-meta")).read(note.name)!!
        assertEquals(book.name,record.sourceId);assertEquals(location,record.target)
        assertArrayEquals(original,book.readBytes())
        handoff("NOTEBOOK");click("Create typed note from selection");form("R411 excerpt note","Body")
        val textNote=store.read().readingAnnotations.single().content as ReadingAnnotation
        assertEquals(anchor,textNote.source);assertEquals("abc",textNote.excerpt)
        has("R411 excerpt note")
        handoff("TUTOR");has("Study the selected passage");has("Study: R410 linked topic");has("Learning path");has("Study materials")
        click("Study: R410 linked topic");has("R410 linked topic");activity.redraw();settle()
        click("Discard reader excerpt");absent("Study the selected passage")
        handoff("unknown");assertNull(activity.readerExcerpt)
        click("Settings");click("Library & storage");has("Browse library");click("Recovery options")
        click("Reading");has("Reader and handwriting settings")
        click("Tutor & Practice");click("Learning preferences");cancel()
        click("Practice");click("Tutor");click("Guided lesson");has("R410 curriculum")
        click("Tutor");click("Revision");has("Flashcards");click("Tutor");click("Problem solving");choose("All topics")
    }

    @Test fun r411TextNotesAndHighlightRegister() {
        val sourceFile=pdf("R411 source")
        val edition=ReaderEdition("local",sourceFile.name,sourceFile.nameWithoutExtension)
        val source=ReaderSourceAnchor.Pdf(edition,0,true,"pdf-glyph-v1:0:0:3:Passage")
        val original=sourceFile.readBytes()
        val root=StudyWorkspace.root(context)
        val excerpt=StudyExcerpt("Passage",source)
        assertThrows(IllegalArgumentException::class.java) {
            StudyReadingAnnotations.register(root,sourceFile,excerpt,AndroidLearningKey,{false}) {root}
        }
        assertTrue(store.read().readingAnnotations.isEmpty())
        assertThrows(IllegalArgumentException::class.java) {
            StudyReadingAnnotations.register(root,sourceFile,excerpt,AndroidLearningKey,{true}) {File(root,"different")}
        }
        StudyReadingAnnotations.register(root,sourceFile,excerpt,AndroidLearningKey,{true}) {root}
        StudyReadingAnnotations.register(root,sourceFile,excerpt,AndroidLearningKey,{true}) {root}
        assertEquals(1,store.read().readingAnnotations.size)
        openActivity()
        click("Notes");click("Text notes and highlights");has("Highlighted passage");has("Passage")
        click("New text note");cancel()
        click("New text note");form("","")
        assertEquals(1,store.read().readingAnnotations.size)
        click("Export protected learning backup");cancel()
        click("Export protected learning backup");positive()
        val picker=shadowOf(activity).nextStartedActivityForResult
        assertEquals(Intent.ACTION_CREATE_DOCUMENT,picker.intent.action)
        shadowOf(activity).receiveResult(picker.intent,Activity.RESULT_CANCELED,Intent());settle()
        click("New text note");form("R411 standalone","First draft")
        has("R411 standalone");has("First draft")
        click("Edit text note");form("R411 standalone","Revised draft")
        has("Revised draft")
        click("Type: All");choose("Text notes");has("R411 standalone");absent("Highlighted passage")
        click("Type: Text notes");choose("Highlighted passages");has("Highlighted passage");absent("R411 standalone")
        click("Type: Highlighted passages");choose("All");has("R411 standalone");has("Highlighted passage")
        click("Search text notes and highlights");form("unmatched");has("No matching text notes or highlighted passages.")
        click("Clear search");has("R411 standalone")
        click("Delete text note");cancel();has("R411 standalone")
        click("Delete text note");positive();absent("R411 standalone")
        click("Remove passage from register");positive();has("No matching text notes or highlighted passages.")
        assertTrue(store.read().readingAnnotations.isEmpty())
        assertArrayEquals(original,sourceFile.readBytes())
        click("Back to notebooks");has("New notebook")
    }

}
