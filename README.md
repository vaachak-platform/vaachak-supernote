# Vaachak for Supernote (वाचक)

[![Android CI](https://github.com/vaachak-platform/vaachak-supernote/actions/workflows/android.yml/badge.svg)](https://github.com/vaachak-platform/vaachak-supernote/actions/workflows/android.yml)
[![Lint & Static Analysis](https://github.com/vaachak-platform/vaachak-supernote/actions/workflows/lint.yml/badge.svg)](https://github.com/vaachak-platform/vaachak-supernote/actions/workflows/lint.yml)
[![Quality Gate Status](https://sonarcloud.io/api/project_badges/measure?project=vaachak-platform_vaachak-supernote&metric=alert_status)](https://sonarcloud.io/summary/new_code?id=vaachak-platform_vaachak-supernote)
[![CodeQL Security Scan](https://github.com/vaachak-platform/vaachak-supernote/actions/workflows/codeql.yml/badge.svg)](https://github.com/vaachak-platform/vaachak-supernote/actions/workflows/codeql.yml)
[![OWASP MobSF Scan](https://github.com/vaachak-platform/vaachak-supernote/actions/workflows/security-scan.yml/badge.svg)](https://github.com/vaachak-platform/vaachak-supernote/actions/workflows/security-scan.yml)
[![Releases](https://img.shields.io/github/v/release/vaachak-platform/vaachak-supernote?label=Releases)](https://github.com/vaachak-platform/vaachak-supernote/releases)
[![Licensing: MIT / AGPL](https://img.shields.io/badge/License-MIT%20%2F%20AGPL-blue.svg)](docs/STUDY_V2_D02.md)
[![Platform: Android 8.1+](https://img.shields.io/badge/Platform-Android_8.1+-green.svg)](docs/INSTALL_INSTRUCTIONS.md)
[![Device: Supernote](https://img.shields.io/badge/Device-Supernote_A5X_·_A6X_·_Nomad_·_Manta-black.svg)](ARCHITECTURE.md)
[![Target: E-Ink](https://img.shields.io/badge/Optimized_for-E--Ink-black.svg)](ARCHITECTURE.md)

Choose the app that fits what you want to read. Both apps can live on the same Supernote and keep separate libraries.

| App | Best for | Where to start |
| --- | --- | --- |
| **Vaachak Study** | PDFs, EPUBs, handwriting, offline Tutor and exam practice | [Illustrated guide](docs/STUDY_USER_GUIDE.md) · [1.0.0 candidate notes](docs/release/STUDY_1.0.0.md) |
| **Vaachak Leisure** | EPUBs, comics, free libraries and OPDS catalogs | [Leisure guide](docs/USER_GUIDE.md) · [Download v1.0.0](https://github.com/vaachak-platform/vaachak-supernote/releases/tag/v1.0.0) |

## Vaachak Study for Supernote

Start with **Library → Import PDF / EPUB**. Open a book, select a passage and turn it into a note or flashcard. To write alongside a book, open its **Details** and choose **New linked notebook**. Return through **Today** to pick up your reading or start a daily plan.

<p><a href="docs/study/screens/today-goal-plan.png"><img src="docs/study/screens/today-goal-plan.png" width="260" alt="Today with a reading shortcut and daily plan"></a> <a href="docs/study/screens/epub-selection-menu.png"><img src="docs/study/screens/epub-selection-menu.png" width="260" alt="EPUB selection menu with note, card and Tutor actions"></a> <a href="docs/study/screens/notebook-native-tools.png"><img src="docs/study/screens/notebook-native-tools.png" width="260" alt="Notebook and handwriting tools"></a></p>

*Supernote A5 X test captures with sample material. [See all 18 screens and instructions](docs/STUDY_USER_GUIDE.md).*

Study works offline and uses one local workspace. Tutor draws on authored lessons and answers. **Practice** includes flashcards, a question bank and timed exams. **Settings → Recovery** provides separate exports for workspace content and learning records.

**Installation** · Look for `study-v1.0.0` on the [Releases page](https://github.com/vaachak-platform/vaachak-supernote/releases) when available. Study targets the arm64 A5 X on Android 8.1. Its package is `org.vaachak.supernote.study`. Keep QA installations and originals because their data does not migrate automatically. [Installation and update guidance](docs/INSTALL_INSTRUCTIONS.md)

**For developers** · [Study architecture](docs/STUDY_V2_ARCHITECTURE.md) · [Roadmap](docs/STUDY_V2_ROADMAP.md) · [Source and device configuration](docs/study/SOURCE.md) · [Study changes](https://github.com/vaachak-platform/vaachak-supernote/pull/47)

## Vaachak Leisure 1.0.0

Leisure is built for the A5 X and A6 X on Android 8.1 and supports newer Supernote models.

See the [1.0.0 release notes](docs/release/RELEASE_NOTES_1.0.0.md).

| Area | Features |
| --- | --- |
| Home | Continue reading, recent books and comics, left navigation rail for Home, Books, Comics, Catalog and Settings |
| Books | EPUB import (copied into app storage). shelf with Reading / Not started / Finished filters, search, sort, grid or list. page count and time left. contents, bookmarks and full-text search. text size, font, spacing, margins, book or Vaachak styling |
| Comics | CBZ / CBR and image-folder import. left-to-right, manga right-to-left, vertical pager, continuous and webtoon layouts. zoom. page strip. per-title view settings |
| E-ink | Pure black-on-white UI, no page-turn animation, optional black flash every N page turns to clear ghosting |
| Catalog | Project Gutenberg, Standard Ebooks, ManyBooks and Wikisource built in. Wikisource lists and searches every book in English, Hindi, Marathi, Sanskrit, Gujarati, Bengali, Tamil and Telugu. add your own OPDS catalogs (Calibre, COPS) with an optional sign-in. browse, search and download EPUB, CBZ and CBR straight to the shelves |
| Privacy | No accounts, no tracking. The only network use is the catalogs you open, over HTTPS only. catalog passwords are encrypted with the Android Keystore |

Leisure 1.0.0 does not include sync, audio or AI.

### Leisure screenshots

See the [Leisure gallery](https://github.com/vaachak-platform/vaachak-supernote/releases/tag/v1.0.0). These commands produce A5 X images at 1404 × 1872.

```bash
tools/supernote_screenshots.sh render    # draws the tour in docs/screens.txt from sample public-domain books
tools/supernote_screenshots.sh device    # or captures each screen from a connected Supernote over adb
```

Both write PNGs to `screenshots/release/`.

## Layout

- `:core` – shared Supernote pieces: e-ink detection, refresh policy, theme, settings.
- `:leisure` – the reading app (`org.vaachak.supernote.leisure`).
- `study-reader/` is the separate Study app with a Kotlin interface, Rust reader and offline learning tools.

The comic engine (`ui/comics`) comes from Leisure Vaachak and is kept close to it so fixes can move between the two.

## Install Leisure

See [installation](docs/INSTALL_INSTRUCTIONS.md). Leisure APKs and `SHA256SUMS` are on the [Releases](https://github.com/vaachak-platform/vaachak-supernote/releases) page. Test APKs come from the latest **Android CI** run (artifact `vaachak-supernote-debug-apk`).

## Build Leisure

Requires JDK 21 and the Android SDK.

```bash
./gradlew :leisure:assembleDebug   # leisure/build/outputs/apk/debug/
./gradlew testDebugUnitTest
```

`minSdk` is 27 and lint treats `NewApi` as an error, so nothing newer than Android 8.1 can be called without a version check. Also run `./gradlew detekt` and `./gradlew :core:lintDebug :leisure:lintDebug` before pushing. see [contributing](CONTRIBUTING.md).

## Documentation

- [Study guide](docs/STUDY_USER_GUIDE.md) and [Study release notes](docs/release/STUDY_1.0.0.md)
- [Leisure user guide](docs/USER_GUIDE.md) and [installation](docs/INSTALL_INSTRUCTIONS.md)
- [Architecture](ARCHITECTURE.md), [roadmap](ROADMAP.md) and [security](SECURITY.md)
- [Contributing](CONTRIBUTING.md) and [quality gates](docs/QUALITY_GATES.md)
- [Leisure 1.0.0 release notes](docs/release/RELEASE_NOTES_1.0.0.md) and [release record](docs/release/RELEASE_RECORD_1.0.0.md)

## License

Independent Vaachak modules and Leisure use MIT (see [LICENSE](LICENSE)). The separate Study reader and its adaptations use AGPL-3.0-only (see [Study reader license](study-reader/LICENSE)). CBR support uses junrar, which carries the UnRAR licence. Catalog downloads use OkHttp (Apache 2.0). `leisure/src/main/res/raw/catalog_roots.pem` is Mozilla's CA certificate list as packaged by [certifi](https://github.com/certifi/python-certifi) 2026.11.20 (MPL 2.0, unmodified apart from comment lines removed).

The Study build retains the original MIT notices for the learning domain. See the [reader provenance](study-reader/STUDY_PROVENANCE.md) and [early architecture record](docs/STUDY_V2_D02.md).
