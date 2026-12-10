package org.vaachak.supernote.core.settings

import android.content.Context
import org.vaachak.supernote.core.model.ComicPageFit
import org.vaachak.supernote.core.model.ComicPreferences
import org.vaachak.supernote.core.model.ComicReadingDirection
import org.vaachak.supernote.core.model.ComicReadingMode

/** Small, synchronous settings store. Everything is local; nothing here is synced. */
class AppSettings(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("vaachak_settings_v1", Context.MODE_PRIVATE)

    var comicPreferences: ComicPreferences
        get() = ComicPreferences(
            readingDirection = enumOr(prefs.getString(KEY_DIRECTION, null), ComicReadingDirection.LEFT_TO_RIGHT),
            readingMode = enumOr(prefs.getString(KEY_MODE, null), ComicReadingMode.SINGLE_PAGE),
            pageFit = enumOr(prefs.getString(KEY_FIT, null), ComicPageFit.FIT_PAGE)
        )
        set(value) {
            prefs.edit()
                .putString(KEY_DIRECTION, value.readingDirection.name)
                .putString(KEY_MODE, value.readingMode.name)
                .putString(KEY_FIT, value.pageFit.name)
                .apply()
        }

    /** Page turns between full-screen flashes; 0 is off. */
    var refreshInterval: Int
        get() = prefs.getInt(KEY_REFRESH, DEFAULT_REFRESH_INTERVAL)
        set(value) { prefs.edit().putInt(KEY_REFRESH, value.coerceIn(0, MAX_REFRESH_INTERVAL)).apply() }

    /** Readium font scale, 1.0 = publisher default. */
    var epubFontScale: Double
        get() = prefs.getFloat(KEY_FONT, 1.4f).toDouble()
        set(value) { prefs.edit().putFloat(KEY_FONT, value.coerceIn(MIN_FONT, MAX_FONT).toFloat()).apply() }

    var epubPublisherStyles: Boolean
        get() = prefs.getBoolean(KEY_PUBLISHER_STYLES, false)
        set(value) { prefs.edit().putBoolean(KEY_PUBLISHER_STYLES, value).apply() }

    companion object {
        const val DEFAULT_REFRESH_INTERVAL = 6
        const val MAX_REFRESH_INTERVAL = 20
        const val MIN_FONT = 0.8
        const val MAX_FONT = 3.0
        private const val KEY_DIRECTION = "comic_direction"
        private const val KEY_MODE = "comic_mode"
        private const val KEY_FIT = "comic_fit"
        private const val KEY_REFRESH = "refresh_interval"
        private const val KEY_FONT = "epub_font_scale"
        private const val KEY_PUBLISHER_STYLES = "epub_publisher_styles"

        private inline fun <reified T : Enum<T>> enumOr(name: String?, fallback: T): T =
            enumValues<T>().firstOrNull { it.name == name } ?: fallback
    }
}
