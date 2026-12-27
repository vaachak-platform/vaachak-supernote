/* SPDX-License-Identifier: AGPL-3.0-only */
package dev.jraghavan.inkread;

public final class StudyR412PresentationChecks {
    static void check(boolean condition) { if (!condition) throw new AssertionError(); }
    public static void rules() {
        for (StudyR412Presentation.AnnotationFilter f : StudyR412Presentation.AnnotationFilter.values()) {
            check(f.accepts(true) == (f != StudyR412Presentation.AnnotationFilter.HIGHLIGHTS));
            check(f.accepts(false) == (f != StudyR412Presentation.AnnotationFilter.NOTES));
            check(!f.getLabel().isEmpty());
        }
        check(StudyR412Presentation.topicStatus(true, true, true).equals("Lesson completed"));
        check(StudyR412Presentation.topicStatus(true, false, true).equals("Prerequisites incomplete"));
        check(StudyR412Presentation.topicStatus(true, false, false).equals("Lesson available"));
        check(StudyR412Presentation.topicStatus(false, false, false).equals("Lesson not authored"));
    }
    public static void main(String[] args) {
        rules();
        System.out.println("PASS: R4.12 real register filter and revision-aware topic presentation rules");
    }
}
