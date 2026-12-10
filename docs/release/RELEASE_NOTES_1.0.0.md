# Vaachak for Supernote 1.0.0

The first full release of Vaachak for Supernote, an offline-first reading app for Supernote e-ink tablets. It is built for the **A5X and A6X on Android 8.1** and also runs on newer Supernote models.

APK: `VaachakSupernote-v1.0.0-release.apk` (application ID `org.vaachak.supernote.leisure`). It installs next to Leisure Vaachak and never replaces it.

## What's new since 0.1

### Catalog
- **Free libraries built in:** Project Gutenberg (Most popular, Newest and search), Standard Ebooks (new releases), ManyBooks and Wikisource.
- **Wikisource in eight languages:** English, Hindi, Marathi, Sanskrit, Gujarati, Bengali, Tamil and Telugu. Pick a language to see every book in it, A to Z, or search that language by title or author. Books download as EPUB from Wikimedia's export service.
- **Your own OPDS catalogs:** add Calibre, Calibre-Web, COPS or any OPDS 1 or OPDS 2 catalog, with an optional sign-in. Passwords are encrypted with the Android Keystore.
- **Browse, search, page and download** EPUB, CBZ and CBR straight onto the Books and Comics shelves. Rows show the format and size, and books already on the shelf say **On shelf**.
- **Works on Android 8.1:** the app carries Mozilla's current root certificates, so sites with newer certificates (such as Project Gutenberg) connect on the A5X. Standard Ebooks' "your download has started" page is followed to the book.

### Redesign
- A left rail for Home, Books, Comics, Catalog and Settings.
- Home with Continue reading and recent books and comics.
- Shelves with Reading / Not started / Finished filters, search, sort, and grid or list.
- Book and comic reader controls laid out for e-ink, plus a settings screen.

### Books and comics (from 0.1)
- EPUB reading with contents, bookmarks, full-text search, text size, fonts, spacing and margins.
- CBZ, CBR and image-folder comics with left-to-right, manga, vertical, continuous and webtoon layouts, zoom and per-title settings.
- Pure black-on-white UI, no page-turn animation, and an optional black flash every N page turns to clear ghosting.

## Privacy and security
- No accounts and no tracking. The only network use is the catalogs you open, over HTTPS only. Cleartext HTTP is blocked.
- A catalog's sign-in is sent only to that catalog's own address.

## Install
Copy the APK to the Supernote and open it from the file manager, or use `adb install -r --no-streaming <apk>` where developer access is available. See [installation](../INSTALL_INSTRUCTIONS.md) and the [user guide](../USER_GUIDE.md).

Verify the download with `SHA256SUMS.txt` from the release: `shasum -a 256 -c SHA256SUMS.txt`.

## Known limitations
- Sync is not in this release. It is planned next.
- ManyBooks' OPDS feed is maintained by ManyBooks; some titles may be missing or slow.
- Standard Ebooks' full catalog needs a Patrons Circle membership; the built-in entry shows new releases.
- Long Wikisource books can take a minute while Wikimedia builds the EPUB.
- PDF, audiobooks and AI features are not part of the Supernote app.
