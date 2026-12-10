# Local release signing and manual GitHub Releases

Production APKs are built and signed on the maintainer's machine. CI never holds signing secrets and assembles only unsigned builds. The release script follows the same format as `tenseven-cosgrove`.

## The key

Vaachak for Supernote has its own release key, separate from Leisure's: `~/.config/vaachak/signing/vaachak-supernote-release.p12`, alias `vaachak-supernote`. Its certificate SHA-256 is registered for `org.vaachak.supernote.leisure` in the Android Developer Console and recorded in [`tools/registered-cert.sha256`](../tools/registered-cert.sha256), which is public. Every future release must use this key, so keep the password in a password manager and an offline backup of the file. Never commit the key, its password, or a `keystore.properties` (all git-ignored).

## Build

From a clean, reviewed commit on `main` with green CI:

```bash
bash tools/build-release.sh KEYSTORE ALIAS VERSION [VERSION_CODE]
# example:
bash tools/build-release.sh ~/.config/vaachak/signing/vaachak-supernote-release.p12 vaachak-supernote 1.0.0
```

The script:

1. Prints the keystore, alias and version, then asks for the keystore password (or reads `VAACHAK_KEYSTORE_PASSWORD`). The key password defaults to it (`VAACHAK_KEY_PASSWORD`).
2. Checks the key is the registered one (`:leisure:verifyRegisteredReleaseKey`), runs the unit tests, builds the signed release and runs release lint.
3. Verifies the APK with `tools/verify-release-apks.sh`: v2/v3 signature by the registered certificate, package `org.vaachak.supernote.leisure`, minSdk 27, version name and code, not debuggable.
4. Writes `VaachakSupernote-VERSION.apk`, `SHA256SUMS`, `SOURCE_COMMIT.txt` and `RELEASE_NOTES.md` (from `docs/release/RELEASE_NOTES_VERSION.md`) to `~/Downloads/vaachak-supernote-release/VERSION` (override with `VAACHAK_RELEASE_DIR`), and prints the install and `gh release create` commands.

VERSION_CODE defaults to MAJOR*10000 + MINOR*100 + PATCH (1.0.0 is 10000) and must be higher than any code already published. The repository must have no uncommitted tracked changes. Instead of the KEYSTORE and ALIAS arguments you can use a git-ignored `keystore.properties` at the repository root (`storeFile`, `storePassword`, `keyAlias`, `keyPassword`) or the `VAACHAK_KEYSTORE*` environment variables, and run `bash tools/build-release.sh VERSION`.

## Verify and publish

1. Smoke-test the signed APK on a Supernote (not only the debug build): `adb install -r --no-streaming <apk>`.
2. `cd ~/Downloads/vaachak-supernote-release/VERSION && shasum -a 256 -c SHA256SUMS`.
3. Screenshots: `tools/supernote_screenshots.sh render` draws the tour in `docs/screens.txt` at A5X size; `tools/supernote_screenshots.sh device` captures it from the tablet over adb. Both write to `screenshots/release/`.
4. Run the printed `gh release create ... --draft` command, adding `screenshots/release/*.png`. Review the draft, then publish.
5. Fill in the artifact table in `docs/release/RELEASE_RECORD_<version>.md`.
