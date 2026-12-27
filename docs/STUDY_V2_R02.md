# Vaachak Study for Supernote 1.0.0 release review

R02 builds from the public PR 47 source. Eleven QA files had already been changed from the private D08 trial tree to take device identity locally. The R02 production changes require a new build and signature. The private D08 trial APK is ineligible for distribution.

## Security and UI

The catalog cover slot has one child. An attached placeholder is replaced only for its current load generation and workspace. Discarded bitmaps are recycled. An open modal disables the palette, clears focus and blocks descendant focus and accessibility until dismissal. Host tests check this transition and the cover replacement. Reader recovery invalidates its controls after an exception. The affected QA and recovery paths no longer send input or exception diagnostics to Logcat. Android backup is explicitly disabled in the release manifest.

The existing MobSF baseline, CodeQL and other checks remain mandatory. The R02 gate compares executable production changes with commit `332c9a9e38020e9ff1cc19b70a858a571ebd48c8`. It requires 80% coverage and mappings for the three changed Kotlin files. Historical source ledgers follow the corresponding statements.

## Build and dependency evidence

Use JDK 21, Rust 1.99.1 with the aarch64-linux-android target, Android SDK 34, and NDK 28.2.13676358 on macOS or 27.2.12479018 on Linux x86_64. From the repository root with ANDROID_HOME set, use a fresh output location with no spaces.

```bash
set -eu
OUT="$(mktemp -d)"
python3 -B tools/study-d08/reproduce.py "$OUT/native"
cd study-reader
DEST=app/src/main/jniLibs/arm64-v8a
mkdir -p "$DEST"
cp "$OUT/native/A/libreader.so" "$DEST/"
python3 -B ../tools/study-reader-pdfium.py android "$DEST/libpdfium.so"
mv "$DEST/pdfium-notices" "$OUT/pdfium-notices"
bash ./gradlew :app:assembleRelease :app:lintRelease --no-configuration-cache
python3 -B ../tools/study-d08/verify.py
python3 -B ../tools/study-d08/reproduce.py apk app/build/outputs/apk/release/app-release-unsigned.apk
```

The native check uses separate Cargo targets, a locked graph and an offline second build. It compares the entire ELF and scans common personal path markers. This establishes repeatability for that host and toolchain only. The separately supplied PDFium binary is checked by digest. Release signing keys and test device identifiers stay local.

The 14 upstream notice files in `study-reader/study-tests/r02-pinned-notices.zip` match the package revisions and Git blobs in `assurance-notice-pins.json`. Only transient download failures can select those bytes. The cache SHA-256, per-file identity, package metadata and independent draft reconstruction are checked. The fallback cannot satisfy the separate Maven, advisory or license review requirements.

## Acceptance

Only use synthetic content for update testing. Check the saved notebook mark, card answer, launcher, catalog placeholder and cover, modal dismissal, palette restoration and reader resume on a physical A5 X. Preserve any installed production data. Keep failed Run A and supplemental Run B as historical evidence. Review owner decisions, hardware timings, security, dependency notices and the exact signed source before any distribution. This document grants no release approval.
