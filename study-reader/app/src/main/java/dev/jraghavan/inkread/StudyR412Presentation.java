/* SPDX-License-Identifier: AGPL-3.0-only */
package dev.jraghavan.inkread;

/** Pure display rules. No access to the renderer, vault or handwriting stores. */
final class StudyR412Presentation {
    private StudyR412Presentation() {}

    enum AnnotationFilter {
        ALL("All"), NOTES("Text notes"), HIGHLIGHTS("Highlighted passages");
        private final String label;

        AnnotationFilter(String label) { this.label = label; }
        public String getLabel() { return label; }

        boolean accepts(boolean note) {
            return this == ALL || (note ? this == NOTES : this == HIGHLIGHTS);
        }
    }

    /** Completion is an exact current topic revision, never inferred from diagnostic scores. */
    static String topicStatus(boolean authored, boolean completed, boolean blocked) {
        if (completed) return "Lesson completed";
        if (blocked) return "Prerequisites incomplete";
        return authored ? "Lesson available" : "Lesson not authored";
    }
}
