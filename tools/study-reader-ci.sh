#!/usr/bin/env bash
set -euo pipefail
ROOT=$(cd "$(dirname "$0")/.." && pwd)
cd "$ROOT/study-reader"
SDK=${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}
: "${SDK:?Android SDK not configured}"
TC="$SDK/ndk/27.2.12479018/toolchains/llvm/prebuilt/linux-x86_64/bin"
test -x "$TC/aarch64-linux-android27-clang"
export CC_aarch64_linux_android="$TC/aarch64-linux-android27-clang"
export AR_aarch64_linux_android="$TC/llvm-ar"
export CARGO_TARGET_AARCH64_LINUX_ANDROID_LINKER="$CC_aarch64_linux_android"
export CARGO_TARGET_DIR="$PWD/target"
mkdir -p build/study-evidence
javac --release 8 -d build/study-evidence app/src/main/java/dev/jraghavan/inkread/PaletteLayoutLifecycle.java app/src/test/java/dev/jraghavan/inkread/StudyPaletteLifecycleChecks.java
java -cp build/study-evidence dev.jraghavan.inkread.StudyPaletteLifecycleChecks
javac --release 8 -d build/study-evidence app/src/main/java/dev/jraghavan/inkread/StudyFiles.java study-tests/StudyFilesSmoke.java
java -cp build/study-evidence dev.jraghavan.inkread.StudyFilesSmoke build/study-evidence/notebook.pdf
javac --release 8 -cp build/study-evidence -d build/study-evidence app/src/test/java/dev/jraghavan/inkread/StudyFilesR2Checks.java
java -cp build/study-evidence dev.jraghavan.inkread.StudyFilesR2Checks | tee build/study-evidence/assurance-r2-publication-tests.txt
javac --release 8 -cp build/study-evidence -d build/study-evidence app/src/main/java/dev/jraghavan/inkread/StudyR49Rules.java app/src/test/java/dev/jraghavan/inkread/StudyR49Checks.java
java -cp build/study-evidence dev.jraghavan.inkread.StudyR49Checks | tee build/study-evidence/assurance-r49-tests.txt
javac --release 8 -d build/study-evidence app/src/main/java/dev/jraghavan/inkread/{StudyEpubRange,StudyR410Routes}.java app/src/test/java/dev/jraghavan/inkread/StudyR410Checks.java
java -cp build/study-evidence dev.jraghavan.inkread.StudyR410Checks | tee build/study-evidence/assurance-r410-tests.txt
javac --release 8 -d build/study-evidence app/src/main/java/dev/jraghavan/inkread/StudyR411Layout.java app/src/test/java/dev/jraghavan/inkread/StudyR411LayoutChecks.java
javac --release 8 -d build/study-evidence app/src/main/java/dev/jraghavan/inkread/StudyR412Presentation.java app/src/test/java/dev/jraghavan/inkread/StudyR412PresentationChecks.java
java -cp build/study-evidence dev.jraghavan.inkread.StudyR411LayoutChecks | tee build/study-evidence/assurance-r411-tests.txt
java -cp build/study-evidence dev.jraghavan.inkread.StudyR412PresentationChecks | tee build/study-evidence/assurance-r412-tests.txt
javac --release 8 -cp build/study-evidence -d build/study-evidence app/src/main/java/dev/jraghavan/inkread/StudyEpubRange.java app/src/main/java/dev/jraghavan/inkread/StudySourceOverlay.java app/src/main/java/dev/jraghavan/inkread/StudyExcerptMenu.java app/src/test/java/dev/jraghavan/inkread/StudyR3Checks.java app/src/test/java/dev/jraghavan/inkread/StudyR31Checks.java app/src/test/java/dev/jraghavan/inkread/StudyR32Checks.java
java -cp build/study-evidence dev.jraghavan.inkread.StudyR3Checks | tee build/study-evidence/assurance-r3-source-tests.txt
java -cp build/study-evidence dev.jraghavan.inkread.StudyR31Checks | tee build/study-evidence/assurance-r31-source-tests.txt
java -cp build/study-evidence dev.jraghavan.inkread.StudyR32Checks | tee build/study-evidence/assurance-r32-source-tests.txt
PYTHONDONTWRITEBYTECODE=1 python3 study-tests/test-assurance-r3-coverage.py 2>&1 | tee build/study-evidence/assurance-r3-coverage-tests.txt
PYTHONDONTWRITEBYTECODE=1 python3 study-tests/test-assurance-r2-coverage.py 2>&1 | tee build/study-evidence/assurance-r2-coverage-tests.txt
javac --release 8 -d build/study-evidence app/src/main/java/dev/jraghavan/inkread/WorkspaceArchive.java
javac --release 21 -cp build/study-evidence -d build/study-evidence "$ROOT/tools/StudyRecoveryArchive.java" "$ROOT/tools/StudyRecoveryArchiveTest.java"
java -cp build/study-evidence StudyRecoveryArchiveTest | tee build/study-evidence/recovery-archive-tests.txt
javac --release 21 -cp build/study-evidence -d build/study-evidence study-tests/StudyQualificationSmoke.java
java -cp build/study-evidence dev.jraghavan.inkread.StudyQualificationSmoke | tee build/study-evidence/host-benchmark.txt
javac --release 21 -encoding UTF-8 -cp build/study-evidence -d build/study-evidence study-tests/StudyFinalCorpusSmoke.java
java -cp build/study-evidence dev.jraghavan.inkread.StudyFinalCorpusSmoke | tee build/study-evidence/final-corpus.txt
javac --release 21 -cp build/study-evidence -d build/study-evidence study-tests/StudyAssuranceCorpusSmoke.java
java -cp build/study-evidence dev.jraghavan.inkread.StudyAssuranceCorpusSmoke reader-core/tests/fixtures | tee build/study-evidence/assurance-corpus.txt
PYTHONDONTWRITEBYTECODE=1 python3 study-tests/test-assurance-pdfium.py 2>&1 | tee build/study-evidence/assurance-pdfium-tests.txt
PYTHONDONTWRITEBYTECODE=1 python3 study-tests/test-qualify-reader.py 2>&1 | tee build/study-evidence/qualification-parser-tests.txt
python3 "$ROOT/tools/study-reader-pdfium.py" host "$PWD/build/study-evidence/libpdfium.so"
cp build/study-evidence/pdfium-notices/artifact.json build/study-evidence/host-pdfium-provenance.json
export VAACHAK_NOTEBOOK_FIXTURE="$PWD/build/study-evidence/notebook.pdf"
export PDFIUM_DYNAMIC_LIB_PATH="$PWD/build/study-evidence/libpdfium.so"
PYTHONDONTWRITEBYTECODE=1 python3 study-tests/assurance-render-corpus.py "$PDFIUM_DYNAMIC_LIB_PATH" build/study-evidence/pdfium-notices/verified-release.tgz build/study-evidence/assurance-render-corpus.json reader-core/tests/fixtures/{minimal,links,outline}.pdf
PYTHONDONTWRITEBYTECODE=1 python3 study-tests/assurance-r2-render.py "$PDFIUM_DYNAMIC_LIB_PATH" build/study-evidence/pdfium-notices/verified-release.tgz build/study-evidence/assurance-r2-render.json reader-core/tests/fixtures/{minimal,links,outline}.pdf
cargo fmt --all --check
cargo clippy --locked --workspace --keep-going -- -D warnings
cargo clippy --locked -p reader-core --features jni-bridge --keep-going -- -D warnings
cargo test --locked --workspace -- --nocapture 2>&1 | tee build/study-evidence/rust-tests.log
if grep -q 'host libpdfium UNVERIFIED' build/study-evidence/rust-tests.log; then echo 'PDFium tests skipped' >&2; exit 1; fi
for name in study_precision_sweep_splits_and_undoes_as_one_edit study_whole_sweep_crosses_between_samples study_sweep_invalid_or_miss_preserves_model study_precision_sweep_removes_dot_and_preserves_miss study_epub_ink_is_layout_partitioned study_source_pin_rejects_foreign_chapter study_source_pin_rejects_missing_glyph study_source_range_rejects_invalid_end study_source_range_endpoints_resolve_after_repagination study_selection_span_refuses_unanchored_glyph study_line_span_pins_follow_clipped_lift_line study_line_span_pins_reject_missing_and_reversed_anchors study_failed_save_blocks_navigation_until_retry study_checked_navigation_preserves_corrupt_destination study_repeated_quarantine_preserves_originals study_repeated_stale_reset_preserves_originals study_epub_rejects_inconsistent_local_header study_zip_image_lookup_prefers_exact_name study_opds_author_without_name_is_safe study_cbz_rejects_inconsistent_local_header study_fontations_bounded_legacy_kerning study_fontations_raster_and_invalid_geometry study_hypher_preserves_utf8_boundaries_and_long_words study_jiff_daily_retains_utc_date study_jiff_opds_retains_utc_date study_font_backend_preserves_old_layout_partition study_fixed_glyph_range_round_trip study_fixed_glyph_range_rejects_drift_and_invalid_indices study_native_handles_refuse_stale_foreign_and_reentrant_access study_native_handle_capacity_is_bounded study_pdf_glyph_locator_real_fixture study_epub_range_reconstructs_after_repagination study_epub_corpus_repeat_render study_pdf_corpus_repeat_render study_pdf_export_callback_rejects_invalid_blocks; do
    grep -Eq "test .*::${name} \.\.\. ok" build/study-evidence/rust-tests.log || { echo "Missing mandatory Study native test: $name" >&2; exit 1; }
done
python3 - build/study-evidence/rust-tests.log <<'PYCOUNTS'
import re, sys
from pathlib import Path
rows = re.findall(r'test result: (?:ok|FAILED)\. (\d+) passed; (\d+) failed; (\d+) ignored;', Path(sys.argv[1]).read_text())
assert rows and sum(int(x[0]) for x in rows) >= 1085, 'Native regression count below baseline'
assert sum(int(x[1]) for x in rows) == 0, 'Native failures'
assert sum(int(x[2]) for x in rows) <= 5, 'Additional ignored tests'
PYCOUNTS
python3 study-tests/closure-metrics.py corpus build/study-evidence/rust-tests.log build/study-evidence/closure-corpus.json
cargo metadata --locked --all-features --format-version 1 > build/study-evidence/cargo-metadata.json
python3 study-tests/verify-maintained-dependencies.py Cargo.lock
bash scripts/check-licenses.sh
bash scripts/check-vendor-neutral.sh
python3 -B "$ROOT/tools/study-d08/reproduce.py" "$PWD/build/r02-native"
DEST="$PWD/app/src/main/jniLibs/arm64-v8a"
mkdir -p "$DEST"
cp build/r02-native/A/libreader.so "$DEST/"
cp build/r02-native/native.json build/study-evidence/r02-native.json
python3 "$ROOT/tools/study-reader-pdfium.py" android "$DEST/libpdfium.so"
mv "$DEST/pdfium-notices" build/study-evidence/android-pdfium-notices
PYTHONDONTWRITEBYTECODE=1 python3 study-tests/assurance-r2-pdfium.py build/study-evidence/pdfium-notices/verified-release.tgz build/study-evidence/android-pdfium-notices/verified-release.tgz build/study-evidence/assurance-r2-pdfium.json
"$TC/llvm-readelf" -h -d --dyn-syms "$DEST/libreader.so" > build/study-evidence/reader-elf.txt
grep -q 'AArch64' build/study-evidence/reader-elf.txt
for symbol in nativeHello nativeStudyEraseSweep nativeStudyPagePin nativeStudyJumpPin nativeLineSpanPins nativeStudyFixedRange nativeStudyRestoreFixedRange nativeStudyRestoreReflowRange; do
    grep -q "Java_dev_jraghavan_inkread_NativeBridge_$symbol" build/study-evidence/reader-elf.txt
done
# Preserve upstream build stack and locked native source. Debug candidate only.
./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebug :app:koverXmlReportDebug --console=plain --no-configuration-cache
python3 study-tests/verify-learning-results.py app/build/test-results/testDebugUnitTest | tee build/study-evidence/learning-tests.txt
APK="$PWD/app/build/outputs/apk/debug/app-debug.apk"
python3 "$ROOT/tools/verify-study-reader.py" "$APK" build/study-evidence/android-pdfium-notices/verified-release.tgz
# Mandatory dedicated reader coverage and all-feature registry dependency audit.
python3 study-tests/qualify-reader.py app/build/reports/kover/reportDebug.xml Cargo.lock build/study-evidence/cargo-metadata.json build/study-evidence/d07-reader-qualification.json
python3 study-tests/closure-metrics.py patch app/build/reports/kover/reportDebug.xml build/study-evidence/closure-jvm-patch.json
python3 study-tests/closure-metrics.py final-patch app/build/reports/kover/reportDebug.xml build/study-evidence/final-jvm-patch.json
python3 study-tests/closure-metrics.py assurance-patch app/build/reports/kover/reportDebug.xml build/study-evidence/assurance-jvm-patch.json
python3 study-tests/closure-metrics.py assurance-r1-patch app/build/reports/kover/reportDebug.xml build/study-evidence/assurance-r1-jvm-patch.json
PYTHONDONTWRITEBYTECODE=1 python3 study-tests/assurance-r1-coverage.py app/build/reports/kover/reportDebug.xml build/study-evidence/assurance-r1-coverage.json
PYTHONDONTWRITEBYTECODE=1 python3 study-tests/assurance-r2-coverage.py jvm app/build/reports/kover/reportDebug.xml build/study-evidence/assurance-r2-coverage.json
PYTHONDONTWRITEBYTECODE=1 python3 study-tests/assurance-r3-coverage.py app/build/reports/kover/reportDebug.xml build/study-evidence/assurance-r3-coverage.json
PYTHONDONTWRITEBYTECODE=1 python3 study-tests/test-assurance-r44-coverage.py 2>&1 | tee build/study-evidence/r44-parser-tests.log
PYTHONDONTWRITEBYTECODE=1 python3 study-tests/test-assurance-r442-coverage.py 2>&1 | tee build/study-evidence/r442-parser-tests.log
PYTHONDONTWRITEBYTECODE=1 python3 study-tests/assurance-r44-coverage.py app/build/reports/kover/reportDebug.xml build/study-evidence/assurance-r44-coverage.json
PYTHONDONTWRITEBYTECODE=1 python3 study-tests/assurance-r442-coverage.py app/build/reports/kover/reportDebug.xml build/study-evidence/assurance-r442-coverage.json
PYTHONDONTWRITEBYTECODE=1 python3 study-tests/test-assurance-r48-coverage.py 2>&1 | tee build/study-evidence/r48-parser-tests.log
PYTHONDONTWRITEBYTECODE=1 python3 study-tests/test-assurance-r49-coverage.py 2>&1 | tee build/study-evidence/r49-parser-tests.log
PYTHONDONTWRITEBYTECODE=1 python3 study-tests/test-assurance-r410-coverage.py 2>&1 | tee build/study-evidence/r410-parser-tests.log
PYTHONDONTWRITEBYTECODE=1 python3 study-tests/test-assurance-r411-coverage.py 2>&1 | tee build/study-evidence/r411-parser-tests.log
PYTHONDONTWRITEBYTECODE=1 python3 study-tests/test-assurance-r412-coverage.py 2>&1 | tee build/study-evidence/r412-parser-tests.log
PYTHONDONTWRITEBYTECODE=1 python3 study-tests/test-assurance-r414-coverage.py 2>&1 | tee build/study-evidence/r414-parser-tests.log
PYTHONDONTWRITEBYTECODE=1 python3 study-tests/assurance-r48-coverage.py app/build/reports/kover/reportDebug.xml build/study-evidence/assurance-r48-coverage.json
PYTHONDONTWRITEBYTECODE=1 python3 study-tests/assurance-r49-coverage.py app/build/reports/kover/reportDebug.xml build/study-evidence/assurance-r49-coverage.json
PYTHONDONTWRITEBYTECODE=1 python3 study-tests/assurance-r410-coverage.py app/build/reports/kover/reportDebug.xml build/study-evidence/assurance-r410-coverage.json
PYTHONDONTWRITEBYTECODE=1 python3 study-tests/assurance-r411-coverage.py app/build/reports/kover/reportDebug.xml build/study-evidence/assurance-r411-coverage.json
PYTHONDONTWRITEBYTECODE=1 python3 study-tests/assurance-r412-coverage.py app/build/reports/kover/reportDebug.xml build/study-evidence/assurance-r412-coverage.json
PYTHONDONTWRITEBYTECODE=1 python3 study-tests/assurance-r414-coverage.py app/build/reports/kover/reportDebug.xml build/study-evidence/assurance-r414-coverage.json
PYTHONDONTWRITEBYTECODE=1 python3 study-tests/assurance-r02-coverage.py app/build/reports/kover/reportDebug.xml build/study-evidence/assurance-r02-coverage.json
# Complete checked-in app source and build tools for the debug artifact, not a public release.
git -C "$ROOT" archive --format=tar.gz --output="$PWD/build/study-evidence/study-reader-corresponding-source.tar.gz" HEAD study-reader tools/study-reader-ci.sh tools/study-reader-pdfium.py tools/verify-study-reader.py docs/STUDY_V2_D02.md docs/STUDY_V2_D03.md docs/STUDY_V2_D04.md docs/STUDY_V2_D05_A.md docs/STUDY_V2_D05_B.md docs/STUDY_V2_D05_C.md docs/STUDY_V2_D06.md docs/STUDY_V2_D07.md docs/STUDY_V2_D07_R2_FINAL.md docs/STUDY_V2_D07_CLOSURE.md docs/STUDY_V2_D07_FINAL.md docs/STUDY_V2_D07_ASSURANCE.md docs/STUDY_V2_D07_ASSURANCE_R1.md docs/STUDY_V2_D07_ASSURANCE_R2.md docs/STUDY_V2_D07_ASSURANCE_R3.md docs/STUDY_V2_ROADMAP.md tools/StudyRecoveryArchive.java tools/StudyRecoveryArchiveTest.java .github/workflows/study-reader.yml .github/workflows/codeql.yml tools/study-d08 docs/STUDY_V2_R02.md
