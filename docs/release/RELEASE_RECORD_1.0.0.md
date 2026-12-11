# Vaachak for Supernote v1.0.0 release record

**Status: published** on December 10, 2026 as [v1.0.0](https://github.com/vaachak-platform/vaachak-supernote/releases/tag/v1.0.0). The maintainer built, signed and verified the APK locally; CI holds no signing secrets.

## Released scope

EPUB books and CBZ / CBR / image-folder comics on the A5X and A6X (Android 8.1), the redesigned rail, Home and shelves, and the Catalog: Project Gutenberg, Standard Ebooks, ManyBooks, Wikisource in eight languages and the reader's own OPDS catalogs. See the [release notes](RELEASE_NOTES_1.0.0.md) and the [user guide](../USER_GUIDE.md).

## Evidence

- [PR #1](https://github.com/vaachak-platform/vaachak-supernote/pull/1) merged: the lean Supernote app, EPUB and comics on Android 8.1.
- [PR #16](https://github.com/vaachak-platform/vaachak-supernote/pull/16) merged: redesign with rail, Home, shelves, reader controls and settings.
- [PR #17](https://github.com/vaachak-platform/vaachak-supernote/pull/17) merged: Catalog with the four free libraries and custom OPDS, bundled Mozilla roots, Standard Ebooks download pages, Wikisource language search and release screenshot tooling. All seven checks passed.
- [PR #18](https://github.com/vaachak-platform/vaachak-supernote/pull/18) merged: every Wikisource book per language, A to Z, and larger catalog text. All seven checks passed. Owner confirmed Wikisource Gujarati listing, search and download on the A5X.
- Owner confirmed ManyBooks downloads on the A5X. Project Gutenberg and Standard Ebooks downloads after the PR #17 fixes are part of the release smoke test (step 4).
- [PR #19](https://github.com/vaachak-platform/vaachak-supernote/pull/19) merged: version 1.0.0, release notes and this record. All seven checks passed.
- [PR #20](https://github.com/vaachak-platform/vaachak-supernote/pull/20) merged: the tenseven-cosgrove release script format, version code 10000 (MAJOR*10000 + MINOR*100 + PATCH), and a check against the registered certificate.
- [PR #21](https://github.com/vaachak-platform/vaachak-supernote/pull/21) and [PR #22](https://github.com/vaachak-platform/vaachak-supernote/pull/22) merged: unit tests no longer need MockK, so the release build's tests run on the maintainer's machine.
- [PR #23](https://github.com/vaachak-platform/vaachak-supernote/pull/23) and [PR #24](https://github.com/vaachak-platform/vaachak-supernote/pull/24) merged: larger covers and titles on the shelves, titles on Home, Home's "All" links open the full shelves, and the Comics shelf laid out like Books. All seven checks passed.

## Release artifact

From the local signed build, as uploaded to the GitHub release.

| Item | Value |
| --- | --- |
| Source commit / v1.0.0 tag | `58a12bf7c4e1c46ca2b082cf8a0b36fd065ba381` |
| Application ID | `org.vaachak.supernote.leisure` |
| Version | `1.0.0` / code `10000` |
| APK | `VaachakSupernote-1.0.0.apk` (3,926,119 bytes) |
| APK SHA-256 | `52785915a1db4e67378f1730344e804571c8d4f849b0f83a81e88edb69fa50c9` |
| Registered certificate SHA-256 | `7ff802ea722d7192a738cc0447e57773134e8a5a9e14d77959f365d9c9548cb5` (the app's own key, alias `vaachak-supernote`) |

## Release steps

1. Merge the release tooling PR with all checks green, and record the registered certificate SHA-256 in `tools/registered-cert.sha256`.
2. On the maintainer's machine, from that commit: `bash tools/build-release.sh ~/.config/vaachak/signing/vaachak-supernote-release.p12 vaachak-supernote 1.0.0` (see [release signing](../RELEASE_SIGNING.md)). It checks the registered certificate, tests, builds, lints, verifies the APK and writes the APK, `SHA256SUMS`, `SOURCE_COMMIT.txt` and release notes to `~/Downloads/vaachak-supernote-release/1.0.0`.
3. Install the signed APK on the A5X and smoke-test: open a book, open a comic, download one book from each built-in catalog.
4. Screenshots: `tools/supernote_screenshots.sh render` (A5X size from sample books) or `tools/supernote_screenshots.sh device` (from the tablet).
5. Run the printed `gh release create v1.0.0 ... --draft` command with the screenshots added. Review, then publish.
6. Fill in the artifact table above and set the status to published.

## Release policy and remaining limitations

- Catalog passwords use an Android Keystore key without user-authentication enforcement. The owner accepted `kotlin:S6288` for this on December 10, 2026. See [Security](../../SECURITY.md).
- No CI or security threshold was weakened, and nothing was added to the detekt baseline.
- Sync is not shipped. PDF, audiobooks and AI are out of scope on Supernote.
