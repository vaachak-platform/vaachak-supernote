package org.vaachak.supernote.leisure

import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.TabRowDefaults
import androidx.compose.material3.TabRowDefaults.tabIndicatorOffset
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.vaachak.supernote.core.common.AppCoroutineConfig
import org.vaachak.supernote.core.settings.AppSettings
import org.vaachak.supernote.core.ui.EinkTheme
import org.vaachak.supernote.leisure.reader.EpubOpener
import org.vaachak.supernote.leisure.reader.EpubReaderActivity
import org.vaachak.supernote.leisure.reader.ReaderSession
import org.vaachak.supernote.leisure.ui.books.BookShelfScreen
import org.vaachak.supernote.leisure.ui.books.BookShelfStore
import org.vaachak.supernote.leisure.ui.comics.ComicReaderScreen
import org.vaachak.supernote.leisure.ui.comics.ComicShelfScreen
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
                    var tab by rememberSaveable { mutableIntStateOf(0) }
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
                        Column(Modifier.fillMaxSize()) {
                            TabRow(
                                selectedTabIndex = tab,
                                containerColor = Color.White,
                                contentColor = Color.Black,
                                indicator = { positions ->
                                    TabRowDefaults.SecondaryIndicator(
                                        Modifier.tabIndicatorOffset(positions[tab]), height = 4.dp, color = Color.Black
                                    )
                                }
                            ) {
                                listOf("Books", "Comics", "Settings").forEachIndexed { index, label ->
                                    Tab(selected = tab == index, onClick = { tab = index },
                                        modifier = Modifier.height(56.dp),
                                        text = { Text(label, style = MaterialTheme.typography.titleMedium) })
                                }
                            }
                            HorizontalDivider(color = Color.Black)
                            when (tab) {
                                0 -> BookShelfScreen(onOpen = ::openBook, refreshKey = shelfRefresh, modifier = Modifier.weight(1f))
                                1 -> ComicShelfScreen(
                                    vaultId = LOCAL_VAULT, isEink = isEink,
                                    onOpenComic = { openComicId = it }, modifier = Modifier.weight(1f)
                                )
                                else -> SettingsScreen(settings, BuildConfig.VERSION_NAME, Modifier.weight(1f))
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
