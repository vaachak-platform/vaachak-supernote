/* SPDX-License-Identifier: AGPL-3.0-only */
package dev.jraghavan.inkread;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.BiConsumer;

/** The selection sheet's excerpt policy. A displayed action and its destination
 * are one typed entry; the Android dialog cannot accidentally route an EPUB
 * label to a fixed-PDF capture, or offer a continuous action without its locator. */
final class StudyExcerptMenu {
    enum Step { START, INTERVENING, FINISH }
    private enum Kind { FRAGMENT, PDF, EPUB }
    private enum Action {
        ADD("Add selected page to excerpt", Kind.FRAGMENT, Step.INTERVENING),
        DONE("Finish multi-page flashcard", Kind.FRAGMENT, Step.FINISH),
        PDF_START("Start continuous PDF excerpt (to page end)", Kind.PDF, Step.START),
        PDF_MIDDLE("Include whole intervening PDF page", Kind.PDF, Step.INTERVENING),
        PDF_END("Finish continuous PDF excerpt (from page start)", Kind.PDF, Step.FINISH),
        EPUB_START("Start continuous EPUB excerpt (to page end)", Kind.EPUB, Step.START),
        EPUB_MIDDLE("Include whole intervening EPUB page", Kind.EPUB, Step.INTERVENING),
        EPUB_END("Finish continuous EPUB excerpt (from page start)", Kind.EPUB, Step.FINISH);

        final String label;
        final Kind kind;
        final Step step;
        Action(String label, Kind kind, Step step) {
            this.label = label;
            this.kind = kind;
            this.step = step;
        }
    }

    private final String range;
    private final List<Action> actions = new ArrayList<>();

    StudyExcerptMenu(String range) {
        this.range = range;
        if (range == null) return;
        actions.addAll(Arrays.asList(Action.ADD, Action.DONE));
        if (range.startsWith("pdf-glyph-v1:")) {
            actions.addAll(Arrays.asList(Action.PDF_START, Action.PDF_MIDDLE, Action.PDF_END));
        } else if (range.startsWith("range:")) {
            actions.addAll(Arrays.asList(Action.EPUB_START, Action.EPUB_MIDDLE, Action.EPUB_END));
        }
    }

    List<String> labels() {
        List<String> labels = new ArrayList<>();
        for (Action action : actions) labels.add(action.label);
        return labels;
    }

    /** Dispatch only an action offered for this exact captured locator.
     * The dialog performs its existing captured-selection validity check before
     * dispatch. The draft methods still validate the locator and source evidence. */
    boolean dispatch(String label, BiConsumer<String, Boolean> fragment,
                     BiConsumer<String, Step> pdf, BiConsumer<String, Step> epub) {
        for (Action action : actions) {
            if (!action.label.equals(label)) continue;
            switch (action.kind) {
                case FRAGMENT: fragment.accept(range, action.step == Step.FINISH); break;
                case PDF: pdf.accept(range, action.step); break;
                case EPUB: epub.accept(range, action.step); break;
            }
            return true;
        }
        return false;
    }
}
