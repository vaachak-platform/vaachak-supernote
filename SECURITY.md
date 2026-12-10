# Security policy — Vaachak for Supernote

## Scope and data boundaries

Version 0.1 is fully offline. The app does not request the `INTERNET` permission, so it cannot send books, comics, reading positions or settings anywhere. Sync and OPDS catalogs are planned for a later phase; when they arrive they will be opt-in and documented here before release.

## Local storage

- Imported EPUBs are copied into app-private `noBackupFilesDir/books`, named by SHA-256. CBR comics and image-folder comics are copied into `noBackupFilesDir/comics`. CBZ comics are read in place through the Android document permission the user granted.
- Shelf records and settings are app-private SharedPreferences. They are not encrypted at rest and contain no credentials.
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
