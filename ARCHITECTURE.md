# Architecture — Vaachak for Supernote

## Modules

- `:core` (Android library): what every Vaachak app on Supernote shares.
  - `eink/EinkDevice`: identifies Supernote (Ratta), BOOX and other e-ink devices from the build fingerprint.
  - `eink/RefreshPolicy`: counts page turns and decides when to clear ghosting.
  - `eink/SupernotePanel`: asks the Supernote firmware's `eink` service for a full refresh by reflection. It returns false where the service is missing.
  - `eink/FlashController` + `FullRefreshFlash`: a Compose overlay that uses the firmware refresh, or draws one black frame as a fallback.
  - `ui/EinkTheme`: a black-on-white Material 3 colour scheme.
  - `settings/AppSettings`: local settings (comic defaults, refresh interval, EPUB font).
- `:leisure` (application `org.vaachak.supernote.leisure`): the reading app.
- Study V2 is planned as a Kotlin/Rust application with a separate device adapter and Study Core. See [Study V2 architecture decision](docs/STUDY_V2_ARCHITECTURE.md).

## Leisure app

`MainActivity` shows a left rail: Home, Books, Comics, Catalog and Settings (Sync is marked Next). Navigation is plain Compose state, and the comic reader replaces the rail while it is open.

**Books.** `BookShelfStore` copies each EPUB into private storage, named by SHA-256, and keeps shelf records as JSON in SharedPreferences. `EpubOpener` reads title, author and cover once at import, using Readium. Reading happens in `EpubReaderActivity`, because Readium's navigator is a Fragment whose factory has to be set before the activity restores. The opened `Publication` is handed over in `ReaderSession`. If the process dies, the reader returns to the shelf instead of restoring. Edge taps turn pages without animation, a centre tap shows the controls, and progress is saved as a Readium locator on every page.

**Catalog.** `catalog/` reads OPDS 1 (Atom, with `XmlPullParser`) and OPDS 2 (JSON) pages, using the same link rules as Vaachak OS on the X4: only free-acquisition or enclosure links count as downloads, and EPUB, CBZ and CBR are kept. `CatalogClient` (OkHttp) is HTTPS only and sends a catalog's sign-in to that catalog's origin only. `CatalogBrowser` holds the page history, paging and search. `CatalogDownloads` downloads into the cache and hands the file to `BookShelfStore` or `ComicShelfStore`. `CatalogStore` keeps the reader's own catalogs, with passwords sealed by the Android Keystore.

**Comics.** The comic engine is carried over from Leisure Vaachak with few changes. It handles CBZ (streamed, never extracted to disk), CBR (junrar, from a private copy) and image folders (packed into a private CBZ). It offers paged left-to-right, right-to-left, vertical pager, continuous and webtoon modes, and keeps per-title view overrides. Leisure Vaachak's single local "vault" is kept as a fixed constant. Supernote changes: a white page background, solid controls, and the refresh flash on page turns.

## Constraints (published Leisure implementation)

- Android 8.1 (API 27) and 2 GB of RAM on the A5X/A6X. There are no native libraries, so 32-bit and 64-bit devices are both covered.
- `INTERNET` is used only by the Catalog screen, over HTTPS.
- EPUB rendering depends on the system WebView. If that proves too old on the A5X, the fallback is a native text renderer (see [roadmap](ROADMAP.md)).
