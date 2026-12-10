@file:OptIn(ExperimentalReadiumApi::class)

package org.vaachak.supernote.leisure.reader

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentContainerView
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import org.json.JSONObject
import org.readium.r2.navigator.epub.EpubNavigatorFactory
import org.readium.r2.navigator.epub.EpubNavigatorFragment
import org.readium.r2.navigator.epub.EpubPreferences
import org.readium.r2.navigator.input.InputListener
import org.readium.r2.navigator.input.TapEvent
import org.readium.r2.navigator.preferences.Theme
import org.readium.r2.navigator.util.DirectionalNavigationAdapter
import org.readium.r2.shared.ExperimentalReadiumApi
import org.readium.r2.shared.publication.Link
import org.readium.r2.shared.publication.Locator
import org.readium.r2.shared.publication.Publication
import org.vaachak.supernote.core.common.AppCoroutineConfig
import org.vaachak.supernote.core.eink.RefreshPolicy
import org.vaachak.supernote.core.eink.SupernotePanel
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
    private lateinit var refreshPolicy: RefreshPolicy
    private lateinit var bookId: String
    private lateinit var publication: Publication
    private lateinit var flashView: View
    private lateinit var chromeView: ComposeView

    private var chromeVisible by mutableStateOf(false)
    private var showToc by mutableStateOf(false)
    private var progression by mutableDoubleStateOf(0.0)
    private var fontScale by mutableDoubleStateOf(1.4)
    private var publisherStyles by mutableStateOf(false)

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
        settings = AppSettings(this)
        store = BookShelfStore(this)
        refreshPolicy = RefreshPolicy(settings.refreshInterval)
        fontScale = settings.epubFontScale
        publisherStyles = settings.epubPublisherStyles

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
            visibility = View.GONE
            setContent { EinkTheme { ReaderChrome() } }
        }
        root.addView(chromeView, match())
        flashView = View(this).apply { setBackgroundColor(Color.BLACK); visibility = View.GONE }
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
            nav.currentLocator.collect { locator -> onLocator(locator) }
        }
    }

    private var lastHref: String? = null
    private var lastPosition: Int? = null

    private fun onLocator(locator: Locator) {
        progression = locator.locations.totalProgression ?: progression
        val href = locator.href.toString()
        val position = locator.locations.position
        val moved = lastHref != null && (href != lastHref || position != lastPosition)
        lastHref = href
        lastPosition = position
        if (moved && refreshPolicy.onPageTurn()) flash()
        val json = locator.toJSON().toString()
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
            flashView.visibility = View.VISIBLE
            flashView.postDelayed({ flashView.visibility = View.GONE }, FLASH_MILLIS)
        }, SETTLE_MILLIS)
    }

    private fun setChrome(visible: Boolean) {
        chromeVisible = visible
        if (!visible) showToc = false
        chromeView.visibility = if (visible) View.VISIBLE else View.GONE
    }

    private fun preferences() = EpubPreferences(
        fontSize = fontScale,
        publisherStyles = publisherStyles,
        theme = Theme.LIGHT,
        scroll = false
    )

    private fun applyPreferences() {
        settings.epubFontScale = fontScale
        settings.epubPublisherStyles = publisherStyles
        navigator?.submitPreferences(preferences())
        flash()
    }

    private fun go(link: Link) {
        navigator?.go(link, animated = false)
        setChrome(false)
    }

    @Composable
    private fun ReaderChrome() {
        BackHandler { setChrome(false) }
        Box(Modifier.fillMaxSize().clickable { setChrome(false) }) {
            Surface(Modifier.align(Alignment.TopCenter).fillMaxWidth(), shadowElevation = 0.dp) {
                Column {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = { finish() }) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back to books")
                        }
                        Text(
                            publication.metadata.title ?: "", Modifier.weight(1f), maxLines = 1,
                            overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium
                        )
                        IconButton(onClick = { showToc = !showToc }) {
                            Icon(Icons.AutoMirrored.Filled.List, contentDescription = "Contents")
                        }
                    }
                    HorizontalDivider(color = androidx.compose.ui.graphics.Color.Black)
                    if (showToc) TocList()
                }
            }
            Surface(Modifier.align(Alignment.BottomCenter).fillMaxWidth()) {
                Column {
                    HorizontalDivider(color = androidx.compose.ui.graphics.Color.Black)
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TextButton(onClick = {
                            fontScale = (fontScale - FONT_STEP).coerceAtLeast(AppSettings.MIN_FONT); applyPreferences()
                        }) { Text("A−", style = MaterialTheme.typography.titleMedium) }
                        Text("${(fontScale * 100).toInt()}%")
                        TextButton(onClick = {
                            fontScale = (fontScale + FONT_STEP).coerceAtMost(AppSettings.MAX_FONT); applyPreferences()
                        }) { Text("A+", style = MaterialTheme.typography.titleLarge) }
                        TextButton(onClick = { publisherStyles = !publisherStyles; applyPreferences() }) {
                            Text(if (publisherStyles) "Book style" else "Vaachak style")
                        }
                        Box(Modifier.weight(1f))
                        Text("${(progression * 100).toInt()}%", style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        }
    }

    @Composable
    private fun TocList() {
        val entries = flatten(publication.tableOfContents.ifEmpty { publication.readingOrder }, 0)
        LazyColumn(Modifier.fillMaxWidth().heightIn(max = 480.dp)) {
            items(entries) { (link, depth) ->
                Text(
                    link.title ?: link.href.toString(),
                    Modifier.fillMaxWidth().clickable { go(link) }
                        .padding(start = (16 + depth * 16).dp, end = 16.dp, top = 12.dp, bottom = 12.dp),
                    maxLines = 2, overflow = TextOverflow.Ellipsis
                )
            }
        }
    }

    private fun flatten(links: List<Link>, depth: Int): List<Pair<Link, Int>> =
        links.flatMap { listOf(it to depth) + flatten(it.children, depth + 1) }

    private fun match() = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)

    override fun onDestroy() {
        super.onDestroy()
        if (isFinishing && ::bookId.isInitialized && ReaderSession.bookId == bookId) ReaderSession.close()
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
