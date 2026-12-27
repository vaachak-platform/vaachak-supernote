# Study for Supernote D08

This private release candidate is based on the R4.14 staged tree on PR 47. Only Study is packaged. The signed production target is org.vaachak.supernote.study, Android 27 through target SDK 34, arm64. Code 1 (1.0.0-rc1) is reserved for a private fresh-install rehearsal. Code 2 (1.0.0) is the candidate. Never distribute the predecessor. Debug remains under .readerqa with opt-in QA suffixes. Gradle cannot fall back to debug release signing. The Study launcher mark comes from the MIT Vaachak Study revision 25c3b36ed014c682a748b239184a18221e38dc24 at study/src/main/res/drawable/ic_study.xml. Preserve the MIT attribution in the APK.

## Build from source

Use the pinned study-reader Gradle wrapper with JDK 21, Android platform 34, SDK build tools and the NDK. For the full automated Linux CI build, see .github/workflows/study-reader.yml and tools/study-reader-ci.sh. The native build uses the locked workspace and the JNI feature. Configure the NDK clang and ar for aarch64-linux-android API 27 as in that script. From study-reader run the following commands with Android SDK and NDK configured.

```bash
set -e
export CARGO_TARGET_DIR="$PWD/target"
cargo build --locked --release -p reader-core --features jni-bridge --target aarch64-linux-android
D="$PWD/app/src/main/jniLibs/arm64-v8a"
mkdir -p "$D"
cp "$CARGO_TARGET_DIR/aarch64-linux-android/release/libreader.so" "$D/"
mkdir -p build/study-pdfium
python3 ../tools/study-reader-pdfium.py android "$PWD/build/study-pdfium/libpdfium.so"
cp build/study-pdfium/libpdfium.so "$D/"
bash gradlew :app:assembleRelease :app:lintRelease --no-configuration-cache
python3 -B ../tools/study-d08/verify.py
```

The local candidate reuses both native libraries from verified R4.14 Run B. It checks the PDFium archive pin separately and validates both native entries in both signed APKs. Rebuilding Rust with a different host or NDK may yield different bytes. No cross-host reproducibility claim. The optional -PstudyD08Predecessor=true is only for the isolated first-install rehearsal. The production label, icon, signing, min/target SDK, Android entry points, network restrictions, retained notices and arm64 payload require separate checks. Sign locally using Android SDK zipalign followed by apksigner with a dedicated key. The build does not require private signing material to produce an unsigned APK. Study is AGPL-3.0-only. Do not mix the separately licensed Leisure application or any signing material into the archive.

## Disposition

No automatic conversion of other workspaces, downgrade, overwrite of known installations or recovery by guessed document identity. The synthetic update tests continuity across two same-source versions. QA and legacy handwriting remain in their original applications. The Run A whole-gesture failure is retained alongside the successful independent Run B. Performance, golden review, production safety, licensing, source completeness, dependency review, current hosted gates and owner acceptance remain independent. This document does not authorize distribution.
