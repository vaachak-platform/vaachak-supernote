package org.vaachak.supernote.leisure.catalog

import android.content.Context
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.vaachak.supernote.leisure.testing.FakeSecretBox

@RunWith(RobolectricTestRunner::class)
class CatalogStoreTest {
    private lateinit var context: Context
    private lateinit var store: CatalogStore

    @Before fun setUp() {
        context = RuntimeEnvironment.getApplication()
        store = CatalogStore(context, FakeSecretBox())
    }

    @Test fun builtInsComeFirstAndCannotBeChanged() {
        assertEquals(listOf("Project Gutenberg", "Standard Ebooks", "ManyBooks", "Wikisource"), store.list().map { it.title })
        assertTrue(store.list().all { it.builtIn && it.url.startsWith("https://") })
        assertTrue(BuiltInCatalogs.all.first().menu.isNotEmpty())
        assertThrows(IllegalArgumentException::class.java) { store.save(BuiltInCatalogs.all.first(), "x", "x.org", "", null) }
    }

    @Test fun openCatalogsSaveWithoutASignIn() {
        val saved = store.save(null, "  ", "books.example.org/opds", "", null)
        assertEquals("books.example.org", saved.title)
        assertEquals("https://books.example.org/opds", saved.url)
        assertNull(saved.username)
        assertTrue(saved.id.startsWith("mine-"))
        assertEquals(listOf(saved), store.mine())
        assertNull(store.login(saved))
    }

    @Test fun passwordsAreSealedAndKeptWhenLeftEmpty() {
        val saved = store.save(null, "Calibre", "https://calibre.example.org/opds", " reader ", "secret")
        assertEquals(CatalogLogin("reader", "secret"), store.login(saved))
        val raw = context.getSharedPreferences("vaachak_catalogs_v1", Context.MODE_PRIVATE).all.values.joinToString()
        assertTrue(!raw.contains("secret"))
        val renamed = store.save(saved, "Home Calibre", saved.url, "reader", null)
        assertEquals(saved.id, renamed.id)
        assertEquals(CatalogLogin("reader", "secret"), store.login(renamed))
        assertEquals(listOf("Home Calibre"), store.mine().map { it.title })
        val changed = store.save(renamed, "Home Calibre", saved.url, "reader", "new")
        assertEquals("new", store.login(changed)?.password)
        val open = store.save(changed, "Home Calibre", saved.url, "", null)
        assertNull(store.login(open))
    }

    @Test fun aSignInNeedsAPasswordExceptForStandardEbooks() {
        val missing = assertThrows(IllegalArgumentException::class.java) {
            store.save(null, "Calibre", "https://calibre.example.org", "reader", "")
        }
        assertTrue(missing.message!!.contains("password"))
        assertThrows(IllegalArgumentException::class.java) {
            store.save(null, "Fake", "https://evil.example.org/standardebooks.org", "me@example.org", null)
        }
        val patron = store.save(null, "Standard Ebooks", "https://standardebooks.org/feeds/opds", "me@example.org", null)
        assertEquals(CatalogLogin("me@example.org", ""), store.login(patron))
    }

    @Test fun insecureAddressesAreRefused() {
        assertThrows(IllegalArgumentException::class.java) { store.save(null, "Old", "http://books.example.org", "", null) }
        assertTrue(store.mine().isEmpty())
    }

    @Test fun removingForgetsTheCatalogAndPassword() {
        val saved = store.save(null, "Calibre", "https://calibre.example.org", "reader", "secret")
        store.remove(saved)
        assertTrue(store.mine().isEmpty())
        assertNull(store.login(saved))
    }

    @Test fun unreadableRecordsAndPasswordsAreSkipped() {
        val prefs = context.getSharedPreferences("vaachak_catalogs_v1", Context.MODE_PRIVATE)
        prefs.edit().putString("catalogs", "not json").commit()
        assertTrue(store.mine().isEmpty())
        val records = """[{"id":"","url":"https://a.org"}, 3, {"id":"mine-x","title":"X","url":"https://x.org","username":"u"}]"""
        prefs.edit().putString("catalogs", records)
            .putString("password_mine-x", "garbage").commit()
        val only = store.mine().single()
        assertEquals("u", only.username)
        assertNull(store.login(only))
    }
}
