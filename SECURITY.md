# Security policy — Vaachak for Supernote

## Scope and data boundaries

The app has no accounts, analytics or crash reporting. It requests the `INTERNET` permission for one purpose: OPDS catalogs that the reader opens on the Catalog screen. Books, comics, reading positions and settings are never uploaded. Sync is planned for a later phase and will be documented here before release.

## Catalogs (network)

- HTTPS only. Certificates are checked against the Android root store plus Mozilla's current root list bundled in the app, because Android 8.1's 2017 store lacks roots that catalogs now use (Project Gutenberg chains to SSL.com TLS RSA Root CA 2022). To update the list, replace `res/raw/catalog_roots.pem` with the PEM blocks of a newer certifi `cacert.pem`. `http://` addresses are refused, cleartext traffic is disabled in the manifest, and a network interceptor rejects any redirect that leaves HTTPS. TLS uses the platform trust store; user-installed certificates are not trusted on Android 7+.
- A catalog's user name and password are sent (HTTP Basic) only to that catalog's own scheme, host and port, never to download mirrors or other sites a page links to. User names and passwords inside an address are refused.
- Passwords are encrypted with an AES-GCM key held in the Android Keystore (`vaachak_catalog_logins`) and stored in app-private preferences. Built-in catalogs need no sign-in.
- That key does not require user authentication (SonarCloud `kotlin:S6288`). The owner accepted this residual risk for catalog passwords on December 10, 2026. Most Supernotes have no screen lock, so an authentication-bound key would make private catalogs unusable. As a result, anyone who can run code as this app, or who has a compromised OS, could use the key. Built-in catalogs store no password. Use a catalog-specific password, not a shared one.
- A download that returns a web page is only followed when the page has a meta refresh (Standard Ebooks' "your download has started" page), at most twice, and only over HTTPS. A catalog's sign-in still goes only to its own origin.
- Responses are untrusted. Catalog pages are limited to 8 MB and 100 rows; XML nesting is limited and DTDs are not processed. Downloads are limited to 1 GB, written to the app cache, and then imported through the same checks as a file the reader picks (EPUB signature and SHA-256 for books; archive limits for comics). The cache copy is deleted afterwards.
- Wikisource lists and searches go to `<language>.wikisource.org` (the MediaWiki API; a search sends its words there) and downloads EPUBs from `ws-export.wmcloud.org`, both Wikimedia services over HTTPS.
- The app sends the user agent `Vaachak-Supernote/1.0 (Android e-reader)` and nothing that identifies the reader.

## Local storage

- Imported EPUBs are copied into app-private `noBackupFilesDir/books`, named by SHA-256. CBR comics and image-folder comics are copied into `noBackupFilesDir/comics`. CBZ comics are read in place through the Android document permission the user granted.
- Shelf records and settings are app-private SharedPreferences. They are not encrypted at rest and contain no credentials. Catalog passwords are kept separately, encrypted as described above.
- Android backup and device transfer are disabled (`allowBackup="false"` plus explicit exclusion rules).
- Removing a book or comic deletes its private copy. No forensic erasure is promised, and an interrupted cleanup can leave unreferenced private files.

## Untrusted input

Books and comics are untrusted files. The comic engine (shared with Leisure Vaachak) streams archives without extracting paths to disk and enforces limits on entries, pages, page size, total decompressed bytes and compression ratio. It rejects unsafe entry names, encrypted and multi-volume RAR files, and images with invalid dimensions. EPUBs are parsed by Readium and rendered in the system WebView. Some Supernote models ship an old WebView, which may not have current security fixes. Treat EPUBs from unknown sources accordingly.

## Firmware integration

On Supernote, the app may call the firmware's hidden `eink` system service (`sendOneFullFrame`) by reflection to clear ghosting. It passes no data, and any failure falls back to drawing a black frame.

## Distribution

Production APKs are signed only on the maintainer's machine. CI builds unsigned debug APKs for testing and holds no signing secrets. See [release signing](docs/RELEASE_SIGNING.md) and [installation](docs/INSTALL_INSTRUCTIONS.md).

## Security qualification

Android CI, Android lint, detekt, SonarCloud, CodeQL and MobSF run on every pull request. Passing CI does not prove the absence of vulnerabilities or of device-specific problems.

## Report a vulnerability privately

Use the repository's [Security advisories page](https://github.com/vaachak-platform/vaachak-supernote/security/advisories) to report privately. If that is unavailable, contact a maintainer privately through a verified channel before sharing details. Do not open a public issue with exploit details. Include the app version, device and firmware, impact, a minimal reproduction and redacted evidence. No response-time SLA is promised.
