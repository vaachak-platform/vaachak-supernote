package org.vaachak.supernote.leisure.screenshots

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.vaachak.supernote.core.settings.AppSettings
import org.vaachak.supernote.core.ui.EinkTheme
import org.vaachak.supernote.leisure.catalog.CatalogScreen
import org.vaachak.supernote.leisure.catalog.CatalogStore
import org.vaachak.supernote.leisure.reader.EpubOpener
import org.vaachak.supernote.leisure.testing.CatalogServer
import org.vaachak.supernote.leisure.testing.CatalogServer.Companion.ATOM
import org.vaachak.supernote.leisure.testing.CatalogServer.Companion.bookEntry
import org.vaachak.supernote.leisure.testing.CatalogServer.Companion.feed
import org.vaachak.supernote.leisure.testing.CatalogServer.Companion.navEntry
import org.vaachak.supernote.leisure.testing.FakeSecretBox
import org.vaachak.supernote.leisure.testing.ShelfSeed
import org.vaachak.supernote.leisure.testing.TestEpub
import org.vaachak.supernote.leisure.ui.AppRail
import org.vaachak.supernote.leisure.ui.Section
import org.vaachak.supernote.leisure.ui.books.BookShelfScreen
import org.vaachak.supernote.leisure.ui.books.BookShelfStore
import org.vaachak.supernote.leisure.ui.comics.ComicReaderScreen
import org.vaachak.supernote.leisure.ui.comics.ComicShelfScreen
import org.vaachak.supernote.leisure.ui.comics.ComicShelfStore
import org.vaachak.supernote.leisure.ui.home.HomeScreen
import org.vaachak.supernote.leisure.ui.settings.SettingsScreen
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Renders the release screenshots at Supernote A5X size (1404 x 1872) with sample public-domain
 * titles, the way `tools/supernote_screenshots.sh render` runs them. Each test is one entry of
 * docs/screens.txt. Pictures go to the folder in the `vaachak.screenshots.dir` system property,
 * or to leisure/build/screenshots, and every one is checked to be a full A5X-size image.
 */
@RunWith(RobolectricTestRunner::class)
class ReleaseScreenshots {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val vault = "supernote-local"
    private val context get() = compose.activity
    private val out = File(System.getProperty("vaachak.screenshots.dir") ?: "build/screenshots").apply { mkdirs() }

    @After fun tearDown() = ShelfSeed.clear(context, vault)

    @Test fun home() {
        seedLibrary()
        show(Section.HOME) { HomeScreen(vault, 0, {}, {}, {}, {}, it) }
        shot("01-home")
    }

    @Test fun books() {
        seedLibrary()
        show(Section.BOOKS) { BookShelfScreen(onOpen = {}, refreshKey = 0, modifier = it) }
        shot("02-books")
    }

    @Test fun comics() {
        seedLibrary()
        show(Section.COMICS) { ComicShelfScreen(vault, isEink = true, onOpenComic = {}, modifier = it) }
        shot("03-comics")
    }

    @Test fun comicReader() {
        val comic = seedLibrary()
        val settings = AppSettings(context)
        compose.setContent {
            EinkTheme {
                Surface(Modifier.fillMaxSize(), color = androidx.compose.ui.graphics.Color.White) {
                    ComicReaderScreen(vault, comic.id, settings.comicPreferences, onBack = {})
                }
            }
        }
        compose.waitForIdle()
        compose.onRoot().performClick() // A tap in the middle shows the controls and page strip.
        shot("04-comic-reader")
    }

    @Test fun catalog() {
        show(Section.CATALOG) { CatalogScreen(vault, it, store = CatalogStore(context, FakeSecretBox())) }
        shot("05-catalog")
        compose.onNodeWithText("Project Gutenberg").performClick()
        compose.waitUntil(TIMEOUT) { compose.onAllNodesWithText("Most popular").fetchSemanticsNodes().isNotEmpty() }
        shot("06-catalog-gutenberg")
    }

    @Test fun catalogBrowse() {
        CatalogServer().use { server ->
            server.atom("/opds", feed("Most popular", SAMPLE_BOOKS.joinToString("") { (title, author) ->
                bookEntry(title, author, "/${title.hashCode()}.epub", length = 300_000L + title.length * 9_000L)
            }, """<link rel="next" href="/opds?page=2" type="$ATOM"/>"""))
            server.atom("/home", feed("My library", navEntry("Most popular", "/opds") + navEntry("Newest", "/opds")))
            val store = CatalogStore(context, FakeSecretBox())
            val mine = store.save(null, "Home library", server.url("/home"), "", null)
            show(Section.CATALOG) { CatalogScreen(vault, it, store = store, client = server.client()) }
            compose.onNodeWithText(mine.title).performClick()
            compose.waitUntil(TIMEOUT) { compose.onAllNodesWithText("Newest").fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithText("Most popular").performClick()
            compose.waitUntil(TIMEOUT) { compose.onAllNodesWithText(SAMPLE_BOOKS.first().first).fetchSemanticsNodes().isNotEmpty() }
            shot("07-catalog-browse")
        }
    }

    @Test fun catalogAdd() {
        show(Section.CATALOG) { CatalogScreen(vault, it, store = CatalogStore(context, FakeSecretBox())) }
        compose.onNodeWithText("Add catalog").performClick()
        shot("08-catalog-add")
    }

    @Test fun settings() {
        seedLibrary()
        show(Section.SETTINGS) { SettingsScreen(AppSettings(context), "1.0.0", it, vault) }
        shot("09-settings")
    }

    private fun show(section: Section, content: @Composable (Modifier) -> Unit) {
        compose.setContent {
            EinkTheme {
                Surface(Modifier.fillMaxSize(), color = androidx.compose.ui.graphics.Color.White) {
                    Row(Modifier.fillMaxSize()) {
                        AppRail(selected = section, onSelect = {})
                        content(Modifier.weight(1f).fillMaxHeight())
                    }
                }
            }
        }
        compose.waitForIdle()
    }

    private fun shot(name: String) {
        compose.waitForIdle()
        // Software-draw the window: Compose's captureToImage waits on a hardware frame Robolectric never sends.
        val root = context.window.decorView
        val bitmap = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
        compose.runOnIdle { root.draw(Canvas(bitmap)) }
        val file = File(out, "$name.png")
        file.outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.PNG, PNG_QUALITY, it)) }
        val fullSize = bitmap.width == A5X_WIDTH && bitmap.height > A5X_HEIGHT * MIN_HEIGHT_SHARE
        assertTrue("$name is ${bitmap.width} x ${bitmap.height}", fullSize)
    }

    /** Books with simple text covers, two of them part read, and one comic. Returns the comic. */
    private fun seedLibrary(): ComicShelfStore.Comic {
        val books = BookShelfStore(context)
        val opener = EpubOpener(context)
        SAMPLE_BOOKS.take(SHELF_BOOKS).forEachIndexed { index, (title, author) ->
            val file = File.createTempFile("sample", ".epub", context.cacheDir)
            file.writeBytes(TestEpub.bytes(title, author, cover = cover(title, author)))
            val book = books.importDownloaded(file, "$title.epub") { epub, coverFile -> runBlocking { opener.metadata(epub, coverFile) } }
            file.delete()
            if (index < 2) books.updateProgress(book.id, "{}", if (index == 0) FIRST_PROGRESS else SECOND_PROGRESS)
        }
        val comicFile = File.createTempFile("sample", ".cbz", context.cacheDir).apply { writeBytes(comicPages()) }
        return ComicShelfStore(context).importDownloaded(vault, comicFile, "The Little Robot", "sample:comic").also { comicFile.delete() }
    }

    private fun cover(title: String, author: String): ByteArray = draw(COVER_WIDTH, COVER_HEIGHT) { canvas, paint ->
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = BORDER
        canvas.drawRect(INSET, INSET, COVER_WIDTH - INSET, COVER_HEIGHT - INSET, paint)
        paint.style = Paint.Style.FILL
        paint.typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD)
        paint.textSize = TITLE_SIZE
        var y = TITLE_TOP
        title.split(" ").chunked(2).forEach { canvas.drawText(it.joinToString(" "), COVER_WIDTH / 2f, y, paint); y += LINE }
        paint.typeface = Typeface.create(Typeface.SERIF, Typeface.ITALIC)
        paint.textSize = AUTHOR_SIZE
        canvas.drawText(author, COVER_WIDTH / 2f, COVER_HEIGHT - AUTHOR_BOTTOM, paint)
    }

    /** A four-page CBZ of simple drawn panels. */
    private fun comicPages(): ByteArray {
        val zip = ByteArrayOutputStream()
        ZipOutputStream(zip).use { out ->
            for (page in 1..COMIC_PAGES) {
                out.putNextEntry(ZipEntry("page%02d.png".format(page)))
                out.write(draw(PAGE_WIDTH, PAGE_HEIGHT) { canvas, paint ->
                    paint.style = Paint.Style.STROKE
                    paint.strokeWidth = BORDER
                    val half = PAGE_HEIGHT / 2f
                    canvas.drawRect(INSET, INSET, PAGE_WIDTH - INSET, half - INSET / 2, paint)
                    canvas.drawRect(INSET, half + INSET / 2, PAGE_WIDTH - INSET, PAGE_HEIGHT - INSET, paint)
                    canvas.drawCircle(PAGE_WIDTH / 2f, half / 2, half / 4, paint)
                    paint.style = Paint.Style.FILL
                    paint.textSize = TITLE_SIZE
                    canvas.drawText("Page $page", PAGE_WIDTH / 2f, half + half / 2, paint)
                })
                out.closeEntry()
            }
        }
        return zip.toByteArray()
    }

    private fun draw(width: Int, height: Int, block: (Canvas, Paint) -> Unit): ByteArray {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(Color.WHITE)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK; textAlign = Paint.Align.CENTER }
        block(Canvas(bitmap), paint)
        return ByteArrayOutputStream().use { check(bitmap.compress(Bitmap.CompressFormat.PNG, PNG_QUALITY, it)); it.toByteArray() }
    }

    private companion object {
        const val TIMEOUT = 10_000L
        const val A5X_WIDTH = 1404
        const val A5X_HEIGHT = 1872
        const val MIN_HEIGHT_SHARE = 0.9
        const val PNG_QUALITY = 100
        const val SHELF_BOOKS = 6
        const val FIRST_PROGRESS = 0.42
        const val SECOND_PROGRESS = 0.13
        const val COVER_WIDTH = 300
        const val COVER_HEIGHT = 450
        const val PAGE_WIDTH = 800
        const val PAGE_HEIGHT = 1200
        const val COMIC_PAGES = 4
        const val INSET = 16f
        const val BORDER = 6f
        const val TITLE_SIZE = 34f
        const val AUTHOR_SIZE = 24f
        const val TITLE_TOP = 150f
        const val LINE = 44f
        const val AUTHOR_BOTTOM = 60f

        /** Public-domain titles, so the pictures show nothing under copyright. */
        val SAMPLE_BOOKS = listOf(
            "Pride and Prejudice" to "Jane Austen",
            "The Time Machine" to "H. G. Wells",
            "Moby Dick" to "Herman Melville",
            "Little Women" to "Louisa May Alcott",
            "The Jungle Book" to "Rudyard Kipling",
            "Kim" to "Rudyard Kipling",
            "Middlemarch" to "George Eliot",
            "Frankenstein" to "Mary Shelley"
        )
    }
}
