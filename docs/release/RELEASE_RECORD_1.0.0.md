# Vaachak for Supernote v1.0.0 release record

**Status: release candidate.** The version PR is open. The signed APK, checksum and GitHub release are added below once the maintainer has built, verified and published them. Signing is local; CI holds no signing secrets.

## Released scope

EPUB books and CBZ / CBR / image-folder comics on the A5X and A6X (Android 8.1), the redesigned rail, Home and shelves, and the Catalog: Project Gutenberg, Standard Ebooks, ManyBooks, Wikisource in eight languages and the reader's own OPDS catalogs. See the [release notes](RELEASE_NOTES_1.0.0.md) and the [user guide](../USER_GUIDE.md).

## Evidence

- [PR #1](https://github.com/vaachak-platform/vaachak-supernote/pull/1) merged: the lean Supernote app, EPUB and comics on Android 8.1.
- [PR #16](https://github.com/vaachak-platform/vaachak-supernote/pull/16) merged: redesign with rail, Home, shelves, reader controls and settings.
- [PR #17](https://github.com/vaachak-platform/vaachak-supernote/pull/17) merged: Catalog with the four free libraries and custom OPDS, bundled Mozilla roots, Standard Ebooks download pages, Wikisource language search and release screenshot tooling. All seven checks passed.
- [PR #18](https://github.com/vaachak-platform/vaachak-supernote/pull/18) merged: every Wikisource book per language, A to Z, and larger catalog text. All seven checks passed. Owner confirmed Wikisource Gujarati listing, search and download on the A5X.
- Owner confirmed ManyBooks downloads on the A5X. Project Gutenberg and Standard Ebooks downloads after the PR #17 fixes are part of the release smoke test (step 4).
- [PR #19](https://github.com/vaachak-platform/vaachak-supernote/pull/19) merged: version 1.0.0, release notes and this record. All seven checks passed.
- Release tooling PR: the tenseven-cosgrove release script format, version code 10000 (MAJOR*10000 + MINOR*100 + PATCH), and a check against the registered certificate.

## Release artifact

To be filled in from the local signed build.

| Item | Value |
| --- | --- |
| Source commit / v1.0.0 tag | _pending_ |
| Application ID | `org.vaachak.supernote.leisure` |
| Version | `1.0.0` / code `10000` |
| APK | `VaachakSupernote-1.0.0.apk` (_size pending_) |
| APK SHA-256 | _pending_ |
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
