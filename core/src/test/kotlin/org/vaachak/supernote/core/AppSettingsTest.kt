package org.vaachak.supernote.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.vaachak.supernote.core.model.ComicPageFit
import org.vaachak.supernote.core.model.ComicPreferences
import org.vaachak.supernote.core.model.ComicReadingDirection
import org.vaachak.supernote.core.model.ComicReadingMode
import org.vaachak.supernote.core.model.LineSpacing
import org.vaachak.supernote.core.model.PageMargins
import org.vaachak.supernote.core.model.ReadingLanguages
import org.vaachak.supernote.core.model.ReadingTypeface
import org.vaachak.supernote.core.model.ShelfSort
import org.vaachak.supernote.core.model.percentOf
import org.vaachak.supernote.core.settings.AppSettings

@RunWith(RobolectricTestRunner::class)
class AppSettingsTest {
    private val settings = AppSettings(RuntimeEnvironment.getApplication())

    @Test fun defaultsSuitEink() {
        assertEquals(ComicPreferences(), settings.comicPreferences)
        assertEquals(AppSettings.DEFAULT_REFRESH_INTERVAL, settings.refreshInterval)
        assertEquals(1.4, settings.epubFontScale, 0.001)
        assertEquals(false, settings.epubPublisherStyles)
    }

    @Test fun comicDefaultsPersist() {
        val chosen = ComicPreferences(
            readingDirection = ComicReadingDirection.RIGHT_TO_LEFT,
            readingMode = ComicReadingMode.WEBTOON,
            pageFit = ComicPageFit.FIT_WIDTH
        )
        settings.comicPreferences = chosen
        assertEquals(chosen, AppSettings(RuntimeEnvironment.getApplication()).comicPreferences)
    }

    @Test fun valuesAreClampedToSafeRanges() {
        settings.refreshInterval = 99
        assertEquals(AppSettings.MAX_REFRESH_INTERVAL, settings.refreshInterval)
        settings.refreshInterval = -3
        assertEquals(0, settings.refreshInterval)
        settings.epubFontScale = 10.0
        assertEquals(AppSettings.MAX_FONT, settings.epubFontScale, 0.001)
        settings.epubFontScale = 0.1
        assertEquals(AppSettings.MIN_FONT, settings.epubFontScale, 0.001)
    }

    @Test fun publisherStylesToggle() {
        settings.epubPublisherStyles = true
        assertTrue(settings.epubPublisherStyles)
    }

    @Test fun unknownStoredValuesFallBackToDefaults() {
        RuntimeEnvironment.getApplication().getSharedPreferences("vaachak_settings_v1", 0).edit()
            .putString("comic_direction", "SIDEWAYS").putString("comic_mode", "").commit()
        assertEquals(ComicReadingDirection.LEFT_TO_RIGHT, settings.comicPreferences.readingDirection)
        assertEquals(ComicReadingMode.SINGLE_PAGE, settings.comicPreferences.readingMode)
    }

    @Test fun readingStyleAndShelfChoicesPersist() {
        assertEquals(ReadingTypeface.SERIF, settings.epubTypeface)
        assertEquals(LineSpacing.NORMAL, settings.epubLineSpacing)
        assertEquals(PageMargins.MEDIUM, settings.epubMargins)
        assertEquals(ShelfSort.RECENT, settings.shelfSort)
        assertFalse(settings.shelfAsList)
        settings.epubTypeface = ReadingTypeface.BOOK
        settings.epubLineSpacing = LineSpacing.RELAXED
        settings.epubMargins = PageMargins.NARROW
        settings.shelfSort = ShelfSort.AUTHOR
        settings.shelfAsList = true
        val again = AppSettings(RuntimeEnvironment.getApplication())
        assertEquals(ReadingTypeface.BOOK, again.epubTypeface)
        assertEquals(LineSpacing.RELAXED, again.epubLineSpacing)
        assertEquals(PageMargins.NARROW, again.epubMargins)
        assertEquals(ShelfSort.AUTHOR, again.shelfSort)
        assertTrue(again.shelfAsList)
    }

    @Test fun readingStyleValuesAndLanguages() {
        assertEquals(1.5, LineSpacing.NORMAL.height, 0.001)
        assertEquals(1.0, PageMargins.MEDIUM.factor, 0.001)
        assertEquals(42, percentOf(0.429))
        assertEquals(listOf("en", "hi", "mr", "sa", "gu", "bn", "ta", "te"), ReadingLanguages.supported.map { it.code })
        assertEquals("English", ReadingLanguages.supported.first().label)
        assertEquals("Tamil · தமிழ்", ReadingLanguages.supported.first { it.code == "ta" }.label)
    }
}
