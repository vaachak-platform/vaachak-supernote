# Roadmap — Vaachak for Supernote

## 1.0.0 (this release)

- Catalog: Project Gutenberg, Standard Ebooks, ManyBooks, Wikisource in eight languages, and your own OPDS catalogs with sign-in. HTTPS only, with bundled root certificates for Android 8.1.
- Redesign: left rail, Home, shelves with filters, search and sort, e-ink reader controls, settings.
- Release screenshot tooling (`tools/supernote_screenshots.sh`).

## v0.1

- Books: EPUB import, shelf, Readium reader, contents, font size, resume.
- Comics: CBZ/CBR/image folders, LTR/RTL/vertical/continuous/webtoon, zoom, per-title settings.
- E-ink: firmware full refresh with black-flash fallback, monochrome UI.
- Platform: minSdk 27, CI, lint, detekt, SonarCloud, CodeQL, MobSF.

## Next: device qualification on the A5X

- Confirm install and sideloading steps on current A5X firmware.
- Check Readium rendering in the A5X WebView. If it fails, build a native EPUB text renderer (parse like `smol-epub`, lay out with Android's own text engine so Indian scripts still shape correctly).
- Confirm whether the firmware `eink` refresh exists on the A5X. Tune refresh timing.
- Measure comic page-turn speed on the PX30. If it's slow, switch CBZ to random-access reads on a private copy, and read the next page ahead.

## Next: sync

- Reading-state sync with [Vaachak Sync Server](https://github.com/vaachak-platform/vaachak-sync-server).

## Active: Study V2 (separate from Leisure)

- [Approved architecture](docs/STUDY_V2_ARCHITECTURE.md) and [tracked milestones](docs/STUDY_V2_ROADMAP.md). Kotlin/Rust rewrite, native document engine, firmware-assisted ink; preserve learning data and existing Leisure. The old Study port is retained as an archived reference.

## Later (Leisure)
- Dictionary lookup and Indian-language reading features shared with the other Vaachak apps.

Out of scope on Supernote: audiobooks, and AI features.
