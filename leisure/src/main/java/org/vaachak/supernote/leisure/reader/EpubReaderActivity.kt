@file:OptIn(ExperimentalReadiumApi::class)

package org.vaachak.supernote.leisure.reader

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.annotation.VisibleForTesting
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ComposeView
import androidx.core.view.isVisible
import androidx.fragment.app.FragmentContainerView
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.readium.r2.navigator.epub.EpubNavigatorFactory
import org.readium.r2.navigator.epub.EpubNavigatorFragment
import org.readium.r2.navigator.epub.EpubPreferences
import org.readium.r2.navigator.input.InputListener
import org.readium.r2.navigator.input.TapEvent
import org.readium.r2.navigator.preferences.FontFamily
import org.readium.r2.navigator.preferences.Spread
import org.readium.r2.navigator.preferences.Theme
import org.readium.r2.navigator.util.DirectionalNavigationAdapter
import org.readium.r2.shared.ExperimentalReadiumApi
import org.readium.r2.shared.publication.Link
import org.readium.r2.shared.publication.Locator
import org.readium.r2.shared.publication.Publication
import org.readium.r2.shared.publication.services.positions
import org.vaachak.supernote.core.common.AppCoroutineConfig
import org.vaachak.supernote.core.eink.RefreshPolicy
import org.vaachak.supernote.core.eink.SupernotePanel
import org.vaachak.supernote.core.model.LineSpacing
import org.vaachak.supernote.core.model.PageMargins
import org.vaachak.supernote.core.model.ReadingTypeface
import org.vaachak.supernote.core.settings.AppSettings
import org.vaachak.supernote.core.ui.EinkTheme
import org.vaachak.supernote.leisure.ui.books.BookShelfStore

/**
 * EPUB reader. Readium's navigator is a Fragment, so it lives in its own activity where the
 * fragment factory can be set before restore, as Readium requires. Page turns are taps on the
 * left/right thirds (no animation, which ghosts badly on e-ink); a centre tap shows the controls.
 */
class EpubReaderActivity : AppCompatActivity() {

    private lateinit var settings: AppSettings
    private lateinit var store: BookShelfStore
    private lateinit var bookmarkStore: BookmarkStore
    private lateinit var refreshPolicy: RefreshPolicy
    private lateinit var bookId: String
    private lateinit var publication: Publication
    private lateinit var flashView: View
    private lateinit var chromeView: ComposeView
    private lateinit var contents: List<Pair<Link, Int>>

    private var chromeVisible by mutableStateOf(false)
    private var panel by mutableStateOf(ReaderPanel.NONE)
    private var progression by mutableDoubleStateOf(0.0)
    private var locator by mutableStateOf<Locator?>(null)
    private var positionCount by mutableIntStateOf(0)
    private var bookmarks by mutableStateOf(emptyList<BookmarkStore.Bookmark>())
    private var search by mutableStateOf(SearchState())
    private var text by mutableStateOf(TextSettingsState(1.4, ReadingTypeface.SERIF, LineSpacing.NORMAL, PageMargins.MEDIUM, false, 0))
    private var positions: List<Locator> = emptyList()

    private val navigator: EpubNavigatorFragment?
        get() = supportFragmentManager.findFragmentByTag(NAVIGATOR_TAG) as? EpubNavigatorFragment

    override fun onCreate(savedInstanceState: Bundle?) {
        val requested = intent.getStringExtra(EXTRA_BOOK_ID)
        val pub = ReaderSession.publication
        if (requested == null || pub == null || ReaderSession.bookId != requested) {
            // The process was killed while reading: Readium cannot restore its fragment. Go back to the shelf.
            supportFragmentManager.fragmentFactory = EpubNavigatorFragment.createDummyFactory()
            super.onCreate(null)
            finish()
            return
        }
        bookId = requested
        publication = pub
        contents = tocEntries(pub)
        settings = AppSettings(this)
        store = BookShelfStore(this)
        bookmarkStore = BookmarkStore(this)
        refreshPolicy = RefreshPolicy(settings.refreshInterval)
        text = TextSettingsState(
            settings.epubFontScale, settings.epubTypeface, settings.epubLineSpacing, settings.epubMargins,
            settings.epubPublisherStyles, settings.refreshInterval
        )
        bookmarks = bookmarkStore.list(bookId)

        val book = store.list().firstOrNull { it.id == bookId }
        val initialLocator = book?.locatorJson?.let { runCatching { Locator.fromJSON(JSONObject(it)) }.getOrNull() }
        progression = book?.progression ?: 0.0

        supportFragmentManager.fragmentFactory = EpubNavigatorFactory(publication).createFragmentFactory(
            initialLocator = initialLocator,
            initialPreferences = preferences()
        )
        super.onCreate(savedInstanceState)

        val root = FrameLayout(this).apply { setBackgroundColor(Color.WHITE) }
        val container = FragmentContainerView(this).apply { id = org.vaachak.supernote.leisure.R.id.reader_container }
        root.addView(container, match())
        chromeView = ComposeView(this).apply {
            isVisible = false
            setContent { EinkTheme { ReaderChrome(chromeState(), Chrome(), TextControls()) } }
        }
        root.addView(chromeView, match())
        flashView = View(this).apply { setBackgroundColor(Color.BLACK); isVisible = false }
        root.addView(flashView, match())
        setContentView(root)

        if (savedInstanceState == null) {
            supportFragmentManager.beginTransaction()
                .add(container.id, EpubNavigatorFragment::class.java, Bundle(), NAVIGATOR_TAG)
                .commitNow()
        }
        val nav = checkNotNull(navigator)
        nav.addInputListener(DirectionalNavigationAdapter(nav, animatedTransition = false))
        nav.addInputListener(object : InputListener {
            override fun onTap(event: TapEvent): Boolean {
                setChrome(!chromeVisible)
                return true
            }
        })
        lifecycleScope.launch {
            positions = withContext(AppCoroutineConfig.io) { runCatching { publication.positions() }.getOrDefault(emptyList()) }
            positionCount = positions.size
        }
        lifecycleScope.launch {
            nav.currentLocator.collect { onLocator(it) }
        }
    }

    private fun chromeState() = ReaderChromeState(
        title = publication.metadata.title.orEmpty(),
        chapter = locator?.let { chapterTitle(contents, it) },
        position = locator?.locations?.position,
        positionCount = positionCount,
        progression = progression,
        bookmarked = locator?.let { current -> bookmarks.any { BookmarkStore.samePage(it, current) } } == true,
        panel = panel,
        contents = contents,
        bookmarks = bookmarks,
        text = text,
        search = search
    )

    private fun onLocator(next: Locator) {
        val previous = locator
        locator = next
        progression = next.locations.totalProgression ?: progression
        val moved = previous != null &&
            (next.href != previous.href || next.locations.position != previous.locations.position)
        if (moved && refreshPolicy.onPageTurn()) flash()
        val json = next.toJSON().toString()
        val value = progression
        lifecycleScope.launch(AppCoroutineConfig.io) {
            runCatching { store.updateProgress(bookId, json, value) }
        }
    }

    /**
     * Clear ghosting: ask the Supernote firmware for a full update, or else draw one black frame
     * over the page, which forces the same full redraw on any e-ink panel.
     */
    private fun flash() {
        flashView.postDelayed({
            if (SupernotePanel.requestFullRefresh(flashView.context)) return@postDelayed
            flashView.isVisible = true
            flashView.postDelayed({ flashView.isVisible = false }, FLASH_MILLIS)
        }, SETTLE_MILLIS)
    }

    @VisibleForTesting
    internal fun setChrome(visible: Boolean) {
        chromeVisible = visible
        if (!visible) panel = ReaderPanel.NONE
        chromeView.isVisible = visible
    }

    private fun preferences() = EpubPreferences(
        fontFamily = when (text.typeface) {
            ReadingTypeface.SERIF -> FontFamily.SERIF
            ReadingTypeface.SANS -> FontFamily.SANS_SERIF
            ReadingTypeface.BOOK -> null
        },
        fontSize = text.fontScale,
        lineHeight = text.spacing.height,
        pageMargins = text.margins.factor,
        publisherStyles = text.publisherStyles,
        theme = Theme.LIGHT,
        scroll = false,
        // The A5X/A6X screens are wide enough in dp that Readium would show two columns; one reads better.
        spread = Spread.NEVER
    )

    private fun applyText(next: TextSettingsState) {
        text = next
        settings.epubFontScale = next.fontScale
        settings.epubTypeface = next.typeface
        settings.epubLineSpacing = next.spacing
        settings.epubMargins = next.margins
        settings.epubPublisherStyles = next.publisherStyles
        navigator?.submitPreferences(preferences())
        flash()
    }

    private fun match() = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)

    override fun onDestroy() {
        super.onDestroy()
        if (isFinishing && ::bookId.isInitialized && ReaderSession.bookId == bookId) ReaderSession.close()
    }

    /** Navigation, bookmarks and search from the reader controls. */
    private inner class Chrome : ReaderChromeActions {
        override fun back() = finish()
        override fun dismiss() = setChrome(false)
        override fun openPanel(panel: ReaderPanel) { this@EpubReaderActivity.panel = panel }

        override fun seek(fraction: Float) {
            positions.getOrNull(positionIndex(fraction, positions.size))?.let(::goTo)
        }

        override fun goTo(link: Link) {
            navigator?.go(link, animated = false)
            setChrome(false)
        }

        override fun goTo(locator: Locator) {
            navigator?.go(locator, animated = false)
            setChrome(false)
        }

        override fun toggleBookmark() {
            val current = locator ?: return
            bookmarkStore.toggle(bookId, current, chapterTitle(contents, current) ?: publication.metadata.title.orEmpty())
            bookmarks = bookmarkStore.list(bookId)
        }

        override fun removeBookmark(bookmark: BookmarkStore.Bookmark) {
            bookmarkStore.remove(bookId, bookmark)
            bookmarks = bookmarkStore.list(bookId)
        }

        override fun refreshNow() = flash()

        override fun search(query: String) {
            val clean = BookSearch.sanitize(query) ?: return
            search = SearchState(query = clean, running = true)
            lifecycleScope.launch {
                val found = withContext(AppCoroutineConfig.io) {
                    runCatching { BookSearch.run(publication, clean) }.getOrDefault(emptyList())
                }
                search = SearchState(query = clean, running = false, results = found, searched = true)
            }
        }
    }

    /** Text panel changes, saved as the defaults for every book. */
    private inner class TextControls : TextActions {
        override fun fontStep(delta: Int) = applyText(
            text.copy(fontScale = (text.fontScale + delta * FONT_STEP).coerceIn(AppSettings.MIN_FONT, AppSettings.MAX_FONT))
        )
        override fun typeface(value: ReadingTypeface) = applyText(text.copy(typeface = value))
        override fun lineSpacing(value: LineSpacing) = applyText(text.copy(spacing = value))
        override fun margins(value: PageMargins) = applyText(text.copy(margins = value))
        override fun publisherStyles(value: Boolean) = applyText(text.copy(publisherStyles = value))
        override fun refreshInterval(value: Int) {
            settings.refreshInterval = value
            refreshPolicy.setInterval(value)
            text = text.copy(refreshInterval = value)
        }
    }

    companion object {
        private const val EXTRA_BOOK_ID = "book_id"
        private const val NAVIGATOR_TAG = "epub_navigator"
        private const val FLASH_MILLIS = 120L
        private const val SETTLE_MILLIS = 80L
        private const val FONT_STEP = 0.1

        fun intent(context: Context, bookId: String): Intent =
            Intent(context, EpubReaderActivity::class.java).putExtra(EXTRA_BOOK_ID, bookId)
    }
}
