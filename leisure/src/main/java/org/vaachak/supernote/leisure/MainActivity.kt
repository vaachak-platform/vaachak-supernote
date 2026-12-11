package org.vaachak.supernote.leisure

import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.vaachak.supernote.core.common.AppCoroutineConfig
import org.vaachak.supernote.core.settings.AppSettings
import org.vaachak.supernote.core.ui.EinkTheme
import org.vaachak.supernote.leisure.catalog.CatalogScreen
import org.vaachak.supernote.leisure.reader.EpubOpener
import org.vaachak.supernote.leisure.reader.EpubReaderActivity
import org.vaachak.supernote.leisure.reader.ReaderSession
import org.vaachak.supernote.leisure.ui.AppRail
import org.vaachak.supernote.leisure.ui.Section
import org.vaachak.supernote.leisure.ui.books.BookShelfScreen
import org.vaachak.supernote.leisure.ui.books.BookShelfStore
import org.vaachak.supernote.leisure.ui.comics.ComicReaderScreen
import org.vaachak.supernote.leisure.ui.comics.ComicShelfScreen
import org.vaachak.supernote.leisure.ui.home.HomeScreen
import org.vaachak.supernote.leisure.ui.settings.SettingsScreen

/** Single local shelf; the comic store keeps the "vault" API from Leisure Vaachak with one fixed vault. */
private const val LOCAL_VAULT = "supernote-local"

class MainActivity : ComponentActivity() {
    private var shelfRefresh by mutableIntStateOf(0)
    private var opening = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val settings = AppSettings(this)
        // This app only targets e-ink, so the shelves always use their e-ink styling.
        val isEink = true
        setContent {
            EinkTheme {
                Surface(Modifier.fillMaxSize(), color = Color.White) {
                    var section by rememberSaveable { mutableStateOf(Section.HOME) }
                    var searchBooks by rememberSaveable { mutableStateOf(false) }
                    // Home's "All books" / "All comics" open the full shelf, not the reading filter.
                    var showAll by rememberSaveable { mutableStateOf(false) }
                    var openComicId by rememberSaveable { mutableStateOf<String?>(null) }
                    val comicId = openComicId
                    if (comicId != null) {
                        ComicReaderScreen(
                            vaultId = LOCAL_VAULT,
                            comicId = comicId,
                            preferences = remember { settings.comicPreferences },
                            refreshInterval = remember { settings.refreshInterval },
                            onBack = { openComicId = null }
                        )
                    } else {
                        Row(Modifier.fillMaxSize()) {
                            AppRail(selected = section, onSelect = { section = it; searchBooks = false; showAll = false })
                            val content = Modifier.weight(1f).fillMaxHeight()
                            when (section) {
                                Section.HOME -> HomeScreen(
                                    vaultId = LOCAL_VAULT, refreshKey = shelfRefresh,
                                    onOpenBook = ::openBook, onOpenComic = { openComicId = it },
                                    onGo = { section = it; showAll = true },
                                    onSearch = { searchBooks = true; section = Section.BOOKS },
                                    modifier = content
                                )
                                Section.BOOKS -> BookShelfScreen(
                                    onOpen = ::openBook, refreshKey = shelfRefresh, modifier = content, startWithSearch = searchBooks,
                                    startWithAll = showAll
                                )
                                Section.COMICS -> ComicShelfScreen(
                                    vaultId = LOCAL_VAULT, isEink = isEink, onOpenComic = { openComicId = it }, modifier = content,
                                    startWithAll = showAll
                                )
                                Section.CATALOG -> CatalogScreen(
                                    vaultId = LOCAL_VAULT, modifier = content, onShelfChanged = { shelfRefresh++ }
                                )
                                else -> SettingsScreen(settings, BuildConfig.VERSION_NAME, content, LOCAL_VAULT)
                            }
                        }
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        shelfRefresh++ // Pick up progress saved by the reader.
    }

    private fun openBook(book: BookShelfStore.Book) {
        if (opening) return
        opening = true
        lifecycleScope.launch {
            try {
                val store = BookShelfStore(this@MainActivity)
                val publication = withContext(AppCoroutineConfig.io) { EpubOpener(this@MainActivity).open(store.file(book)) }
                if (publication == null) {
                    Toast.makeText(this@MainActivity, "This book could not be opened.", Toast.LENGTH_LONG).show()
                } else {
                    ReaderSession.start(book.id, publication)
                    startActivity(EpubReaderActivity.intent(this@MainActivity, book.id))
                }
            } finally {
                opening = false
            }
        }
    }
}
