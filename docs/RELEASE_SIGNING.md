# Local release signing and manual GitHub Releases

Production APKs are built and signed on the maintainer's machine. CI never holds signing secrets.

## Build

From a clean, reviewed commit with green CI and the intended `app-versionName` / `app-versionCode` in `gradle/libs.versions.toml`:

```bash
bash tools/release/build-interactive-release.sh
```

The script prompts for the keystore path, alias and passwords without echoing them. It passes them to Gradle only as child-process environment variables (`ORG_GRADLE_PROJECT_VAACHAK_*`), then prints the APK paths and SHA-256 checksums. This app has its own release key, `~/.config/vaachak/signing/vaachak-supernote-release.p12` with alias `vaachak-supernote` (the script's defaults), separate from Leisure's. Its SHA-256 certificate fingerprint is registered for `org.vaachak.supernote.leisure` in the Android Developer Console. Every future release must use this same key, so keep the password in a password manager and an offline backup of the file. The app has its own application ID, so it never updates or replaces Leisure Vaachak.

## Verify and publish

1. `apksigner verify --verbose --print-certs <apk>`: check that the certificate is the registered one.
2. Smoke-test the signed release APK on a Supernote (not only the debug build).
3. `shasum -a 256 <apk> > SHA256SUMS.txt`, then `shasum -a 256 -c SHA256SUMS.txt`.
4. Screenshots: `tools/supernote_screenshots.sh render` draws the tour in `docs/screens.txt` at A5X size; `tools/supernote_screenshots.sh device` captures it from the tablet over adb. Both write to `screenshots/release/`.
5. Create a draft GitHub release with the version tag, source commit, APK, checksum file and screenshots, plus the device results and known limitations (start from `docs/release/RELEASE_NOTES_<version>.md`). Review it, then publish.
6. Fill in the artifact table in `docs/release/RELEASE_RECORD_<version>.md`.
