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
- Version PR: version 1.0.0 / code 2. Link and check results added on merge.

## Release artifact

To be filled in from the local signed build.

| Item | Value |
| --- | --- |
| Source commit / v1.0.0 tag | _pending_ |
| Application ID | `org.vaachak.supernote.leisure` |
| Version | `1.0.0` / code `2` |
| APK | `VaachakSupernote-v1.0.0-release.apk` (_size pending_) |
| APK SHA-256 | _pending_ |
| Registered certificate SHA-256 | _pending_ (`apksigner verify --verbose --print-certs`); the app's own key, alias `vaachak-supernote` |

## Release steps

1. Merge the version PR with all checks green.
2. On the maintainer's machine, from that commit: `bash tools/release/build-interactive-release.sh` (see [release signing](../RELEASE_SIGNING.md)).
3. `apksigner verify --verbose --print-certs <apk>` and check the certificate is the registered one.
4. Install the signed APK on the A5X and smoke-test: open a book, open a comic, download one book from each built-in catalog.
5. `shasum -a 256 VaachakSupernote-v1.0.0-release.apk > SHA256SUMS.txt`, then `shasum -a 256 -c SHA256SUMS.txt`.
6. Screenshots: `tools/supernote_screenshots.sh render` (A5X size from sample books) or `tools/supernote_screenshots.sh device` (from the tablet).
7. Draft a GitHub release with tag `v1.0.0` on the merged commit, the APK, `SHA256SUMS.txt`, the screenshots and these release notes. Review, then publish.
8. Fill in the artifact table above and set the status to published.

## Release policy and remaining limitations

- Catalog passwords use an Android Keystore key without user-authentication enforcement. The owner accepted `kotlin:S6288` for this on December 10, 2026. See [Security](../../SECURITY.md).
- No CI or security threshold was weakened, and nothing was added to the detekt baseline.
- Sync is not shipped. PDF, audiobooks and AI are out of scope on Supernote.
