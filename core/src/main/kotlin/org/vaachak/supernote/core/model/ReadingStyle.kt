package org.vaachak.supernote.core.model

private const val COMPACT_LINES = 1.2
private const val NORMAL_LINES = 1.5
private const val RELAXED_LINES = 1.8
private const val NARROW_MARGINS = 0.5
private const val MEDIUM_MARGINS = 1.0
private const val WIDE_MARGINS = 1.6
private const val PERCENT = 100

/** Typeface for reflowable books. [BOOK] uses the book's own fonts. */
enum class ReadingTypeface(val label: String) { SERIF("Serif"), SANS("Sans"), BOOK("Book’s own") }

/** Line height multipliers handed to the EPUB renderer. */
enum class LineSpacing(val label: String, val height: Double) {
    COMPACT("Compact", COMPACT_LINES), NORMAL("Normal", NORMAL_LINES), RELAXED("Relaxed", RELAXED_LINES)
}

/** Page margin multipliers handed to the EPUB renderer. */
enum class PageMargins(val label: String, val factor: Double) {
    NARROW("Narrow", NARROW_MARGINS), MEDIUM("Medium", MEDIUM_MARGINS), WIDE("Wide", WIDE_MARGINS)
}

/** Shelf ordering, shared by books and comics. */
enum class ShelfSort(val label: String) { RECENT("Recent"), TITLE("Title"), AUTHOR("Author") }

/** Whole percent for a 0–1 reading progression, rounded down. */
fun percentOf(progression: Double): Int = (progression * PERCENT).toInt()
