# Installing on a Supernote

Choose the matching entry on [GitHub Releases](https://github.com/vaachak-platform/vaachak-supernote/releases). The apps have different package IDs and can coexist.

## Vaachak Study

1. Look for `study-v1.0.0` and download `VaachakStudy-Supernote-v1.0.0.apk` with `SHA256SUMS.txt` when available. Study 1.0.0 targets the Supernote A5 X running Android 8.1 with arm64.
2. In the download folder on your Mac, run `shasum -a 256 VaachakStudy-Supernote-v1.0.0.apk` and compare the result with the APK entry. Stop on a mismatch.
3. Copy the verified APK to your device and open it in the file manager if your firmware supports sideloading. With authorized developer access and only the intended device connected, another option for a **first install** is `adb install --no-streaming VaachakStudy-Supernote-v1.0.0.apk`.
4. Launch **Vaachak Study**. See the [illustrated guide](STUDY_USER_GUIDE.md) for importing, writing and making a backup.

For a future update, export workspace content and retain your source documents first. Use a newer signed Study APK with the same package `org.vaachak.supernote.study` and signer. If installation reports a certificate conflict or downgrade, stop and keep the installed app. Uninstalling or clearing data can destroy local notebooks. Older QA and legacy installations remain independent.

## Vaachak Leisure

1. Get the APK:
   - Test builds: open the latest successful **Android CI** run on GitHub and download the `vaachak-supernote-debug-apk` artifact. The debug app is `org.vaachak.supernote.leisure.debug`.
   - Releases: download the APK and `SHA256SUMS` from the Releases page and check them with `shasum -a 256 -c SHA256SUMS`.
2. Copy the APK to the Supernote over USB or Browse & Access.
3. Install it the way your firmware allows sideloading: open the APK from the file manager, or use `adb install` where developer access is available. The steps differ by firmware version.
4. Open **Vaachak** from the apps list. Use **+** on Books to add EPUBs, and **+** on Comics to add CBZ/CBR files or an image folder.

Release builds and debug builds have different application IDs, so both can be installed side by side.
