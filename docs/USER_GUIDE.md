# Vaachak Leisure for Supernote

For PDF reading, handwriting, flashcards and Tutor, open the [Vaachak Study guide](STUDY_USER_GUIDE.md).

The rail on the left goes to **Home**, **Books**, **Comics**, **Catalog** and **Settings**. **Sync** is marked *Next*. It arrives in a later version.

## Home

<p>
<img src="screenshots/01-home.png" alt="Home with Continue reading, recent books and recent comics" width="320">
</p>

- **Continue reading** reopens the last book or comic you were reading and haven't finished.
- Below it are your recent books and comics. **All books ›** and **All comics ›** open the full shelves.
- The search button opens the Books shelf with search ready.

## Books

<p>
<img src="screenshots/02-books.png" alt="Books shelf with Reading, All, Not started and Finished chips" width="320">
<img src="screenshots/08-catalog-add.png" alt="Picking an EPUB from the Supernote's Document folder" width="320">
</p>

- Tap **Add EPUB** to add a book from the Document folder. The book is copied into Vaachak, so it keeps opening even if you move the original file.
- The chips filter the shelf: **Reading**, **All**, **Not started** and **Finished**.
- The buttons at the top search by title or author, sort by recent, title or author, and switch between a grid and a list.
- Each book's **⋮** menu has **Read** and **Remove from shelf**.

### Reading a book

<p>
<img src="screenshots/10-book-reader.png" alt="A book open with the reader controls showing" width="320">
</p>

- Tap the left or right side of the page to turn pages. Tap the middle to show the controls.
- The top bar shows the chapter. It also has **search in book** and a **bookmark** button for the current page.
- The bottom bar shows **Page X of Y**, how far you are and roughly how long is left. Drag the slider to jump.
- **Contents** lists the chapters. **Bookmarks** lists your bookmarks, and you can remove them there. **Refresh** clears e-ink ghosting now.
- **Text** sets the text size, font, line spacing and margins. It also switches between **Vaachak style** (clean, consistent text) and **Book style** (the publisher's styling), and sets how often the screen fully refreshes. These choices apply to every book.

## Comics

<p>
<img src="screenshots/03-comics.png" alt="Comics shelf with Reading and All chips" width="320">
<img src="screenshots/04-comic-reader.png" alt="A comic open with the page strip and Layout, Direction, Fit and Refresh controls" width="320">
</p>

- Tap **+** for a CBZ or CBR file, or **Import image folder** for a folder of pages.
- Tap the page edges to turn pages, pinch to zoom, and double-tap to reset zoom. Tap the middle for controls.
- The page strip at the bottom jumps to any page.
- **Layout** sets single page, vertical pager, continuous scroll or webtoon. **Direction** sets left to right or right to left (manga). **Fit** sets fit page, fit width or fill screen. These choices are saved for each comic. **Reset to my defaults** goes back to your Settings.
- **Refresh** clears e-ink ghosting now.

## Catalog

Catalog downloads free books over Wi-Fi. Books go to the Books shelf. CBZ and CBR comics go to Comics.

<p>
<img src="screenshots/05-catalog.png" alt="Catalog with the four free libraries and My catalogs" width="320">
<img src="screenshots/06-catalog-gutenberg.png" alt="Project Gutenberg menu" width="320">
<img src="screenshots/07-catalog-browse.png" alt="Standard Ebooks newest books with Download buttons" width="320">
</p>

- **Free libraries** come built in: **Project Gutenberg**, **Standard Ebooks** (new releases; the full catalog is for Patrons Circle members), **ManyBooks** and **Wikisource**.
- Tap a library to browse it. Tap a row with **›** to open a section. Book rows show the format and size, with a **Download** button. A book you already have shows **On shelf**.
- The search button searches the catalog, when the catalog supports search. **Previous page** and **Next page** are at the bottom of long lists. The back button goes up one page.
- **Add catalog** adds your own OPDS catalog, such as Calibre's content server or COPS. Only `https://` addresses work. A user name and password are optional. The password is encrypted on the Supernote and is only sent to that catalog's own address. **Edit** and **Remove** are on each of your catalogs.
- **Wikisource** opens a list: **English: ready to read**, then **all books** in English, Hindi, Marathi, Sanskrit, Gujarati, Bengali, Tamil and Telugu. Pick a language to see every book in it, A to Z, with **Next page** to go on. Tap the search icon on that list to search that language by title or author, in the language's own script for the best results. Each row is a whole work. **Download** asks Wikimedia's export service to build the EPUB, which can take a minute for long books.
- Standard Ebooks patrons can add `https://standardebooks.org/feeds/opds` with their email as the user name and no password.

## Settings

<p>
<img src="screenshots/09-settings.png" alt="Settings: reading, language, library and about" width="320">
</p>

- **Reading**
  - **Full screen refresh**: how often the screen fully refreshes (every 3, 6 or 10 page turns, or off).
  - **Books**: the default font, spacing, margins and style.
  - **Comics**: the starting layout, direction and fit.
- **Language** lists the book languages that the language update will support: English, Hindi, Marathi, Sanskrit, Gujarati, Bengali, Tamil and Telugu. The app's own text stays in English.
- **Library** shows how many books and comics are on this Supernote. Sync is coming next.

Vaachak goes online only when you open a catalog, and only over HTTPS. There are no accounts and no tracking.
