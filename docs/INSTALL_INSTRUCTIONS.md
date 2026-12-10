# Installing on a Supernote

1. Get the APK:
   - Test builds: open the latest successful **Android CI** run on GitHub and download the `vaachak-supernote-debug-apk` artifact. The debug app is `org.vaachak.supernote.leisure.debug`.
   - Releases: download the APK and `SHA256SUMS.txt` from the Releases page and check them with `shasum -a 256 -c SHA256SUMS.txt`.
2. Copy the APK to the Supernote over USB or Browse & Access.
3. Install it the way your firmware allows sideloading: open the APK from the file manager, or use `adb install` where developer access is available. The steps differ by firmware version.
4. Open **Vaachak** from the apps list. Use **+** on Books to add EPUBs, and **+** on Comics to add CBZ/CBR files or an image folder.

Release builds and debug builds have different application IDs, so both can be installed side by side.
