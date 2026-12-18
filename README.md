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

Offline-first Vaachak reading apps for Supernote e-ink tablets. Built for the **A5X / A6X on Android 8.1 (API 27)**, and works on newer Supernote models too.

Part of the [Vaachak Platform](https://github.com/vaachak-platform), alongside [Leisure Vaachak](https://github.com/vaachak-platform/vaachak-mobile) for Android 11+, [Vaachak Study](https://github.com/vaachak-platform/vaachak-study) and [Vaachak OS](https://github.com/vaachak-platform/vaachak-os).

## What's in 1.0.0

See the [1.0.0 release notes](docs/release/RELEASE_NOTES_1.0.0.md).

| Area | Features |
| --- | --- |
| Home | Continue reading, recent books and comics, left navigation rail for Home, Books, Comics, Catalog and Settings |
| Books | EPUB import (copied into app storage); shelf with Reading / Not started / Finished filters, search, sort, grid or list; page count and time left; contents, bookmarks and full-text search; text size, font, spacing, margins, book or Vaachak styling |
| Comics | CBZ / CBR and image-folder import; left-to-right, manga right-to-left, vertical pager, continuous and webtoon layouts; zoom; page strip; per-title view settings |
| E-ink | Pure black-on-white UI, no page-turn animation, optional black flash every N page turns to clear ghosting |
| Catalog | Project Gutenberg, Standard Ebooks, ManyBooks and Wikisource built in; Wikisource lists and searches every book in English, Hindi, Marathi, Sanskrit, Gujarati, Bengali, Tamil and Telugu; add your own OPDS catalogs (Calibre, COPS) with an optional sign-in; browse, search and download EPUB, CBZ and CBR straight to the shelves |
| Privacy | No accounts, no tracking. The only network use is the catalogs you open, over HTTPS only; catalog passwords are encrypted with the Android Keystore |

Not in this version: sync (next phase), audio and AI (not planned for Supernote).

## Screenshots

Release screenshots are attached to each [GitHub release](https://github.com/vaachak-platform/vaachak-supernote/releases). To make them yourself at A5X size (1404 × 1872):

```bash
tools/supernote_screenshots.sh render    # draws the tour in docs/screens.txt from sample public-domain books
tools/supernote_screenshots.sh device    # or captures each screen from a connected Supernote over adb
```

Both write PNGs to `screenshots/release/`.

## Layout

- `:core` – shared Supernote pieces: e-ink detection, refresh policy, theme, settings.
- `:leisure` – the reading app (`org.vaachak.supernote.leisure`).
- `study-reader/` is the separate AGPL Study candidate with native reading and the D03 offline learning shell; see [D03](docs/STUDY_V2_D03.md). The legacy experimental port is not a published Study release.

The comic engine (`ui/comics`) comes from Leisure Vaachak and is kept close to it so fixes can move between the two.

## Install on a Supernote

See [installation](docs/INSTALL_INSTRUCTIONS.md). Signed APKs and `SHA256SUMS` are on the [Releases](https://github.com/vaachak-platform/vaachak-supernote/releases) page. Test APKs come from the latest **Android CI** run (artifact `vaachak-supernote-debug-apk`).

## Build

Requires JDK 21 and the Android SDK.

```bash
./gradlew :leisure:assembleDebug   # leisure/build/outputs/apk/debug/
./gradlew testDebugUnitTest
```

`minSdk` is 27 and lint treats `NewApi` as an error, so nothing newer than Android 8.1 can be called without a version check. Also run `./gradlew detekt` and `./gradlew :core:lintDebug :leisure:lintDebug` before pushing; see [contributing](CONTRIBUTING.md).

## Documentation

- [User guide](docs/USER_GUIDE.md) and [installation](docs/INSTALL_INSTRUCTIONS.md)
- [Architecture](ARCHITECTURE.md), [roadmap](ROADMAP.md) and [security](SECURITY.md)
- [Contributing](CONTRIBUTING.md) and [quality gates](docs/QUALITY_GATES.md)
- [1.0.0 release notes](docs/release/RELEASE_NOTES_1.0.0.md) and [release record](docs/release/RELEASE_RECORD_1.0.0.md)

## Study for Supernote — V2 (foundation candidate)

The approved direction is a Vaachak-owned Kotlin/Rust architecture inspired by InkRead, with selective reuse if necessary, native PDF/EPUB pagination, firmware-assisted handwriting and offline learning. Performance is an architecture gate. See [architecture decision](docs/STUDY_V2_ARCHITECTURE.md) and [implementation roadmap](docs/STUDY_V2_ROADMAP.md). SN-V2-D01 introduces an opt-in native foundation library and host Rust primitives. See the [D01 foundation record](docs/STUDY_V2_D01.md) for scope and qualification gaps. D02 adds an isolated, AGPL-3.0-only Study reader candidate under `study-reader/` using pinned InkRead source; see [D02](docs/STUDY_V2_D02.md). Leisure and the independent D01 foundation remain MIT. No production Study release is included.

## License

Independent Vaachak modules and Leisure: MIT (see [LICENSE](LICENSE)). The separate Study reader and its adaptations: AGPL-3.0-only (see [Study reader license](study-reader/LICENSE)). CBR support uses junrar, which carries the UnRAR licence. Catalog downloads use OkHttp (Apache 2.0). `leisure/src/main/res/raw/catalog_roots.pem` is Mozilla's CA certificate list as packaged by [certifi](https://github.com/certifi/python-certifi) 2026.11.20 (MPL 2.0, unmodified apart from comment lines removed).

The [D03 learning candidate](docs/STUDY_V2_D03.md) reuses the published Vaachak Study learning domain with a private unencrypted local store and native E Ink shell. Original MIT notices are retained in the combined AGPL Study build. Complete functional, visual, migration, security and physical-device release qualification remains outstanding.

The [D04 consolidated candidate](docs/STUDY_V2_D04.md) adds bounded swept erasers, source links, layout-partitioned EPUB ink, durable practice, notebook metadata and expanded qualification. Legacy migration, full release and hardware qualification remain open.
