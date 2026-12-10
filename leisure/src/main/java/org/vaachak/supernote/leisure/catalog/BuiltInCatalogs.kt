package org.vaachak.supernote.leisure.catalog

/** Free public-domain catalogs that come with the app. They cannot be edited or removed. */
object BuiltInCatalogs {
    private const val GUTENBERG = "https://www.gutenberg.org/ebooks/search.opds/"
    const val GUTENBERG_SEARCH = "$GUTENBERG?query={searchTerms}"

    val all: List<Catalog> = listOf(
        Catalog(
            id = "builtin-gutenberg",
            title = "Project Gutenberg",
            url = "$GUTENBERG?sort_order=downloads",
            builtIn = true,
            menu = listOf(
                CatalogEntry("Most popular", navHref = "$GUTENBERG?sort_order=downloads"),
                CatalogEntry("Newest", navHref = "$GUTENBERG?sort_order=release_date")
            ),
            searchTemplate = GUTENBERG_SEARCH,
            note = "Over 70,000 free public-domain books"
        ),
        Catalog(
            id = "builtin-standard-ebooks",
            title = "Standard Ebooks",
            url = "https://standardebooks.org/feeds/atom/new-releases",
            builtIn = true,
            note = "Carefully produced public-domain classics. New releases are free; the full catalog is for Patrons Circle members"
        ),
        Catalog(
            id = "builtin-manybooks",
            title = "ManyBooks",
            url = "https://manybooks.net/opds/index.php",
            builtIn = true,
            note = "Free ebooks, mostly public domain"
        ),
        Catalog(
            id = "builtin-wikisource",
            title = "Wikisource",
            url = "https://ws-export.wmcloud.org/opds/en/Ready_for_export.xml",
            builtIn = true,
            note = "English Wikisource books that are ready to export"
        )
    )
}
