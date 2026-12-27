# Vaachak Study for Supernote

Study 1.0.0 · Supernote A5 X · Android 8.1 · arm64

Read a chapter, mark a passage and turn it into a question you can review later. This guide follows that workflow on the Supernote A5 X.

[1. Install Study and find your way](#start) · [2. Import a book and organize it](#library) · [3. Navigate a PDF or EPUB](#reader) · [4. Turn a passage into a note or card](#passages) · [5. Write in a notebook and correct a stroke](#ink) · [6. Set a goal and use offline Tutor](#tutor) · [7. Review cards and practice questions](#practice) · [8. Adjust the display and protect your workspace](#settings)

These are original Supernote A5 X screen captures from the R4.14 visual tests. The titles, dates, passages and scores are examples. A new workspace starts empty.

<a id="start"></a>

## 1. Install Study and find your way

1. Download **VaachakStudy-Supernote-v1.0.0.apk** and **SHA256SUMS.txt** from the **study-v1.0.0** entry on [GitHub Releases](https://github.com/vaachak-platform/vaachak-supernote/releases) when available. The separate **v1.0.0** entry is for Leisure. If you only see Leisure, wait for the Study release.
2. On a Mac, open Terminal in the download folder and run `shasum -a 256 VaachakStudy-Supernote-v1.0.0.apk`. Compare all 64 characters with the line for that APK in SHA256SUMS.txt. Stop if they differ.
3. Copy the verified APK to the tablet over USB and open it from the file manager if your firmware permits installation. Open **Vaachak Study**. Use the left rail to switch between Today, Library, Notes, Tutor, Practice and Settings.
4. **Keep your existing apps and files.** Study uses `org.vaachak.supernote.study` and starts its own local workspace. It cannot pick up the data in a QA or legacy installation automatically. Never clear an old workspace to fix a signing conflict.

<p><a href="study/screens/today-goal-plan.png"><img alt="Today shows your last book, recent notebooks and study plan once you have added material." src="study/screens/today-goal-plan.png" width="268"></a></p>

<a id="library"></a>

## 2. Import a book and organize it

1. Choose **Library → Import PDF / EPUB** and select a file. Study keeps an app-private copy. Keep your original file somewhere safe.
2. Choose **Read** to open the book or **Details** to edit the displayed title and author, check the edition or start a notebook for this book.
3. Choose **Manage collections → Create collection**. Return to **Details → Collection membership** to add the book. Removing a collection leaves its publications and handwriting in place.
4. **Missing a title?** Clear the search and set the collection and format filters back to all. Check the next page if the count is larger than the number of visible books.

<p><a href="study/screens/library-catalog-grid.png"><img alt="Search and filters sit above the grid. Each book offers Read and Details." src="study/screens/library-catalog-grid.png" width="268"></a> <a href="study/screens/document-details.png"><img alt="Document details brings together the edition, linked notebooks and flashcards." src="study/screens/document-details.png" width="268"></a> <a href="study/screens/collections-managed.png"><img alt="Browse or rename a collection without moving its books." src="study/screens/collections-managed.png" width="268"></a></p>

<a id="reader"></a>

## 3. Navigate a PDF or EPUB

1. Tap the center of the page with a finger to show the bottom controls. Use **Previous page**, **Next page** or **Jump to page**. Open **Contents** to move by chapter when the book provides a contents list.
2. For a PDF, use **Zoom −** and **Zoom +** to change the page magnification. For an EPUB, **Text −** and **Text +** change the type size and can move text to different pages.
3. **Choose an EPUB layout before writing.** Ink stays associated with its layout. If marks disappear after changing text size, return to the original layout. Study keeps older ink separate to avoid placing it over the wrong text.
4. Use **Search** to find text and **Save & back** to leave the reader. If an old image lingers on the e-ink screen, try **Refresh**.

<p><a href="study/screens/pdf-reader-controls.png"><img alt="PDF controls include page navigation, search and zoom." src="study/screens/pdf-reader-controls.png" width="268"></a> <a href="study/screens/epub-reader-controls.png"><img alt="EPUB controls put text sizing in the same position as PDF zoom." src="study/screens/epub-reader-controls.png" width="268"></a></p>

<a id="passages"></a>

## 4. Turn a passage into a note or card

1. Use the **Define** tool and drag across selectable text with the pen. Check the passage at the top of the menu before choosing an action. A scanned page may have no selectable text.
2. Choose **Highlight** to mark the passage. For a typed annotation, choose **Add note → Create typed note from selection**, enter a title and note, then choose **Save**. Find it again under **Notes → Text notes and highlights**.
3. Choose **Create flashcard** to use the passage in a deck, or **Ask offline Tutor** to study it with local material. Review the selected text before saving a card.
4. For an excerpt that crosses EPUB pages, choose **Start continuous EPUB excerpt**, include any whole pages in between, then use **Finish continuous EPUB excerpt** on the final selection. **Clear multi-page excerpt** abandons the draft.

<p><a href="study/screens/epub-selection-menu.png"><img alt="Selection actions include a note, a flashcard and an offline Tutor prompt." src="study/screens/epub-selection-menu.png" width="268"></a> <a href="study/screens/text-note-editor.png"><img alt="The typed note editor has separate Title and Note fields." src="study/screens/text-note-editor.png" width="268"></a></p>

<a id="ink"></a>

## 5. Write in a notebook and correct a stroke

1. Choose **Notes → New notebook**. Enter a title and a page count from 1 to 100. To tie a notebook to a book, start from **Library → Details → New linked notebook** instead.
2. Open the notebook, expand the tool palette and select **Pen**. Write on the page. Drag the palette by its handle if it covers your writing. Choose **Lasso** and circle ink to select it.
3. To change how the eraser behaves, open **Settings → Reading → Eraser**. Choose precision to cut a gap or whole stroke to remove an entire line. Back on the page, choose **Eraser**, cross the ink once with the writing tip and lift. Use **Undo** or **Redo** if needed.
4. Use **Reader controls** to show the bottom bar. Choose **Save & back** and reopen the notebook from **Notes** to check your work. For a linked notebook, open its details and use **Return to** to revisit the source book.

<p><a href="study/screens/notebook-native-tools.png"><img alt="The right-hand palette shows Pen selected, with eraser, lasso, undo and redo below." src="study/screens/notebook-native-tools.png" width="268"></a> <a href="study/screens/note-linked-detail.png"><img alt="A linked notebook offers a return route to its source." src="study/screens/note-linked-detail.png" width="268"></a></p>

<a id="tutor"></a>

## 6. Set a goal and use offline Tutor

1. From **Today**, choose **Set a learning goal** or **Edit study goal**. Set a daily budget of 5 to 180 minutes, then choose the pace, depth, level and hints. Use **Daily learning plan** to see suggested work.
2. Choose **Tutor → Open curriculum → New curriculum**. Name the curriculum and use **Add topic** to organize objectives and prerequisites. Open a topic to start an available lesson or diagnostic.
3. Tutor uses authored lessons and answers stored locally. A passage can lead to a related topic when one exists. If no lesson appears, check the topic and its linked materials.
4. Use **Save & leave** to pause a lesson. To see where to focus next, open **Coverage, recall and understanding** in Tutor.

<p><a href="study/screens/tutor-populated.png"><img alt="Tutor connects a selected passage with local topics, study materials and progress." src="study/screens/tutor-populated.png" width="268"></a> <a href="study/screens/tutor-lesson.png"><img alt="A lesson can ask you to acknowledge an objective before continuing." src="study/screens/tutor-lesson.png" width="268"></a></p>

<a id="practice"></a>

## 7. Review cards and practice questions

1. Choose **Practice → Decks and flashcards → Create deck**. Select the deck, choose **New flashcard**, and enter a question and answer.
2. Choose **Review due cards** in Practice. Try to answer before choosing **Reveal answer**. Rate your recall using **Again**, **Hard**, **Good** or **Easy**. Each choice shows the next interval for that card.
3. Use **Question bank** to add questions. Start **Quick practice**, choose an answer and tap **Check answer**. Read the explanation, then save the result. Use **Results and mistakes** for later review.
4. Choose **Exam setup and history → Start timed exam** when ready. The timer continues if you leave the app. After submitting, choose **Review answers** or **Retry missed questions**.

<p><a href="study/screens/flashcard-revealed.png"><img alt="A revealed card shows the answer and four review intervals." src="study/screens/flashcard-revealed.png" width="268"></a> <a href="study/screens/practice-checked-answer.png"><img alt="A checked answer shows the correct response and explanation." src="study/screens/practice-checked-answer.png" width="268"></a> <a href="study/screens/exam-results.png"><img alt="Exam history includes scores, answer review and a way to retry missed questions." src="study/screens/exam-results.png" width="268"></a></p>

<a id="settings"></a>

## 8. Adjust the display and protect your workspace

1. **Settings** has seven sections. Use **Appearance** for text size, **Library & storage** for publications and collections, **Reading** for reader controls, refresh and erasing, and **Tutor & Practice** for learning preferences. **About** identifies the app.
2. In **Data & privacy**, you can enable the device-credential workspace lock if your device supports it. New learning records use device-bound encryption. Books, handwriting, metadata and settings remain unencrypted in local storage.
3. Close the reader before opening **Recovery → Export encrypted workspace content**. Choose a trusted destination, keep the passphrase separately and keep another copy off the tablet. The export covers books, ink, notebook metadata and protected learning data.
4. **Keep a separate record** of bookmarks, reading positions, fonts, collections, edited author labels and settings. These are outside the workspace export. **Export protected learning backup** covers learning data only.
5. Use **Restore encrypted workspace content** in a fresh workspace. If your current workspace has data, preserve it. Use the inspection options in **Recovery** for interrupted operations and keep the original files.

<p><a href="study/screens/settings-reading.png"><img alt="Reading groups the display, eraser and EPUB preferences." src="study/screens/settings-reading.png" width="268"></a> <a href="study/screens/settings-privacy.png"><img alt="Data &amp; privacy explains the limits of local encryption." src="study/screens/settings-privacy.png" width="268"></a> <a href="study/screens/settings-recovery.png"><img alt="Recovery separates workspace exports from learning-only backups." src="study/screens/settings-recovery.png" width="268"></a></p>

## Verify the signer

The SHA-256 fingerprint of the Study signing certificate is `79096af41a91fb508855f9d25451f4622fe84ab15edafd81c7a9dfd5ef2632f5`. Each APK has its own file checksum.
