# Roadmap — Vaachak for Supernote

## v0.1 (this release)

- Books: EPUB import, shelf, Readium reader, contents, font size, resume.
- Comics: CBZ/CBR/image folders, LTR/RTL/vertical/continuous/webtoon, zoom, per-title settings.
- E-ink: firmware full refresh with black-flash fallback, monochrome UI.
- Platform: minSdk 27, CI, lint, detekt, SonarCloud, CodeQL, MobSF.

## Next: device qualification on the A5X

- Confirm install and sideloading steps on current A5X firmware.
- Check Readium rendering in the A5X WebView. If it fails, build a native EPUB text renderer (parse like `smol-epub`, lay out with Android's own text engine so Indian scripts still shape correctly).
- Confirm whether the firmware `eink` refresh exists on the A5X. Tune refresh timing.
- Measure comic page-turn speed on the PX30. If it's slow, switch CBZ to random-access reads on a private copy, and read the next page ahead.

## Phase 2: library and sync

- OPDS catalogs (Calibre content server, Calibre-Web), opt-in network access.
- Reading-state sync with [Vaachak Sync Server](https://github.com/vaachak-platform/vaachak-sync-server).

## Later

- `:study` app for PDFs and notes on `:core`, with Vaachak's own pen-ink model.
- Dictionary lookup and Indian-language reading features shared with the other Vaachak apps.

Out of scope on Supernote: audiobooks, and AI features.
