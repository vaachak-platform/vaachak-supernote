# Vaachak for Supernote (वाचक)

Offline-first Vaachak reading apps for Supernote e-ink tablets. Built for the **A5X / A6X on Android 8.1 (API 27)**, and works on newer Supernote models too.

Part of the [Vaachak Platform](https://github.com/vaachak-platform), alongside [Leisure Vaachak](https://github.com/vaachak-platform/vaachak-mobile) for Android 11+, [Vaachak Study](https://github.com/vaachak-platform/vaachak-study) and [Vaachak OS](https://github.com/vaachak-platform/vaachak-os).

## What's in v0.1

| Area | Features |
| --- | --- |
| Books | EPUB import (copied into app storage), cover shelf, reading progress, table of contents, font size, book or Vaachak styling |
| Comics | CBZ / CBR and image-folder import; left-to-right, manga right-to-left, vertical pager, continuous and webtoon layouts; zoom; per-title view settings |
| E-ink | Pure black-on-white UI, no page-turn animation, optional black flash every N page turns to clear ghosting |
| Privacy | Fully offline. The app does not request the INTERNET permission |

Not in this version: sync, OPDS catalogs (next phase), audio and AI (not planned for Supernote).

## Layout

- `:core` – shared Supernote pieces: e-ink detection, refresh policy, theme, settings.
- `:leisure` – the reading app (`org.vaachak.supernote.leisure`).
- A future `:study` app will reuse `:core`.

The comic engine (`ui/comics`) comes from Leisure Vaachak and is kept close to it so fixes can move between the two.

## Install on a Supernote

1. Download the APK from the latest CI run (artifact `vaachak-supernote-debug-apk`) or a release.
2. Copy it to the Supernote's `EXPORT` or `Document` folder over USB or Supernote Partner/Browse & Access.
3. On the device, open the APK from the file manager and allow installing apps when asked. On older firmware, sideloading may need to be turned on under Settings › Security & Privacy, or done with `adb install` if your firmware has developer access.

## Build

Requires JDK 21 and the Android SDK.

```bash
./gradlew :leisure:assembleDebug   # leisure/build/outputs/apk/debug/
./gradlew testDebugUnitTest
```

`minSdk` is 27 and lint treats `NewApi` as an error, so nothing newer than Android 8.1 can be called without a version check.

## License

MIT. See [LICENSE](LICENSE). CBR support uses junrar, which carries the UnRAR licence.
