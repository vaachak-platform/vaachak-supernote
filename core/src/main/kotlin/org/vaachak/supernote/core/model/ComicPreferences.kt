package org.vaachak.supernote.core.model

/** Default comic view, used until a title gets its own override in the reader. */
enum class ComicReadingDirection { LEFT_TO_RIGHT, RIGHT_TO_LEFT }
enum class ComicReadingMode { SINGLE_PAGE, VERTICAL_SCROLL, VERTICAL_PAGER, WEBTOON }
enum class ComicPageFit { FIT_PAGE, FIT_WIDTH }

data class ComicPreferences(
    val readingDirection: ComicReadingDirection = ComicReadingDirection.LEFT_TO_RIGHT,
    val readingMode: ComicReadingMode = ComicReadingMode.SINGLE_PAGE,
    val pageFit: ComicPageFit = ComicPageFit.FIT_PAGE,
    val tapToTurn: Boolean = true,
    val useVolumeKeys: Boolean = false,
    val preloadNextPage: Boolean = true,
    val reduceMotion: Boolean = true
)
