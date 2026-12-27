/* SPDX-License-Identifier: AGPL-3.0-only */
package dev.jraghavan.inkread;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** Explicit route identity for a transient reader selection; unknown routes fail closed. */
final class StudyR410Routes {
    private StudyR410Routes() {}
    static final String EXTRA = "study_excerpt_action";
    static final String NOTE = "Add note";
    static final String TUTOR = "Ask offline Tutor";
    enum Destination {
        FLASHCARD("Flashcards"), NOTEBOOK("Notebooks"), TUTOR("Tutor");
        final String page;
        Destination(String page) { this.page = page; }
    }
    static Destination destination(String wire) {
        return wire == null ? Destination.FLASHCARD : Destination.valueOf(wire);
    }
    static boolean exact(String locator) {
        return locator != null && (locator.startsWith("pdf-glyph-v1:") || locator.startsWith("range:"));
    }
    static List<String> actions(String locator) {
        return exact(locator) ? Arrays.asList(NOTE, TUTOR) : Collections.emptyList();
    }
}
