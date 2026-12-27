/* SPDX-License-Identifier: AGPL-3.0-only */
package dev.jraghavan.inkread;

public final class StudyR46LayoutChecks {
    static void eq(Object expected, Object actual) {
        if (!expected.equals(actual)) throw new AssertionError(expected + " != " + actual);
    }
    static void adaptive() {
        eq(777, StudyR46Layout.contentDp(1000,1f,false));
        eq(952, StudyR46Layout.contentDp(1000,1f,true));
        eq(352, StudyR46Layout.contentDp(400,1f,false));
        eq(0, StudyR46Layout.contentDp(20,1f,false));
        eq(false, StudyR46Layout.paired(599,1f));
        eq(true, StudyR46Layout.paired(600,1f));
        eq(false, StudyR46Layout.paired(700,1.2f));
        eq(true, StudyR46Layout.paired(737,1.2f));
        eq(false, StudyR46Layout.settingsSplit(581,1f));
        eq(true, StudyR46Layout.settingsSplit(582,1f));
        eq(3, StudyR46Layout.coverColumns(777,1f));
        eq(2, StudyR46Layout.coverColumns(737,1.2f));
        eq(1, StudyR46Layout.coverColumns(352,1f));
        eq(1, StudyR46Layout.coverColumns(0,1f));
    }
    static void titles() {
        String id="1234567890abcdef1234567890abcdef1234567890abcdef1234567890abcdef";
        eq("Untitled PDF · 12345678",StudyR46Layout.visibleTitle(null,id+".pdf"));
        eq("Untitled EPUB · 12345678",StudyR46Layout.visibleTitle(id,id+".epub"));
        eq("Untitled PDF · 12345678",StudyR46Layout.visibleTitle(id+".pdf",id+".pdf"));
        eq("Physics",StudyR46Layout.visibleTitle(" Physics ",id+".pdf"));
        eq("Lecture",StudyR46Layout.visibleTitle(null,"Lecture.pdf"));
        eq("Notebook · 12345678",StudyR46Layout.visibleTitle(null,"notebook-12345678-1234-1234-1234-123456789012.pdf"));
        eq("Study notes",StudyR46Layout.visibleTitle("Study notes","notebook-12345678-1234-1234-1234-123456789012.pdf"));
    }
    public static void main(String[] args) {
        adaptive();titles();System.out.println("PASS: actual R4.6 adaptive layout boundaries, all typography regimes, edition-safe visible titles");
    }
}
