/* SPDX-License-Identifier: AGPL-3.0-only */
package dev.jraghavan.inkread;
import java.util.Arrays;

public final class StudyR410Checks {
    static void check(boolean ok) { if (!ok) throw new AssertionError("Selection route contract"); }
    public static void routes() {
        check(StudyR410Routes.destination(null) == StudyR410Routes.Destination.FLASHCARD);
        check(StudyR410Routes.destination("NOTEBOOK").page.equals("Notebooks"));
        check(StudyR410Routes.destination("TUTOR").page.equals("Tutor"));
        check(StudyR410Routes.destination("FLASHCARD").page.equals("Flashcards"));
        try { StudyR410Routes.destination("unknown"); throw new AssertionError("Unknown route accepted"); }
        catch (IllegalArgumentException expected) { }
        check(StudyR410Routes.actions(null).isEmpty());
        check(StudyR410Routes.actions("pdf-page:0").isEmpty());
        check(StudyR410Routes.actions("pin:{}").isEmpty());
        check(StudyR410Routes.actions("pdf-glyph-v1:0:0:1:abc").equals(Arrays.asList("Add note", "Ask offline Tutor")));
        check(StudyR410Routes.actions("range:sample").size() == 2);
        check(!StudyEpubRange.validSelection("range:bad"));
        String pin = "{\"chapter_index\":0,\"chapter_id\":\"chapter\",\"chapter_start\":0,\"chapter_end\":2147483647,\"node_position\":0,\"text_offset\":0,\"xpath\":[0]}";
        check(StudyEpubRange.validSelection("range:{\"start\":"+pin+",\"end\":"+pin+"}"));
    }
    public static void main(String[] args) { routes(); System.out.println("PASS: R4.10 production route, exact-selection eligibility and range validation"); }
}
