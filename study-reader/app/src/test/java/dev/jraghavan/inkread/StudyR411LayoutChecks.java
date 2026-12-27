/* SPDX-License-Identifier: AGPL-3.0-only */
package dev.jraghavan.inkread;

public final class StudyR411LayoutChecks {
    static void check() {
        if (StudyR411Layout.signedPanelHeight(1872, 1.4125f, 95, 703) != 1152 ||
            StudyR411Layout.signedPanelHeight(1872, 1.4125f, 1200, 1440) != -1183 ||
            StudyR411Layout.signedPanelHeight(1000, 1f, 425.3f, 510.5f) != 477 ||
            StudyR411Layout.signedPanelHeight(1000, 1f, 520.1f, 600) != -508 ||
            StudyR411Layout.signedPanelHeight(1000, 1f, 0, 1000) != 240 ||
            StudyR411Layout.signedPanelHeight(180, 1f, 0, 180) != 180)
            throw new AssertionError("Selection clearance");
        if (StudyR411Layout.selectionWidthDp(0) != 0 ||
            StudyR411Layout.selectionWidthDp(719) != 0 ||
            StudyR411Layout.selectionWidthDp(720) != 360 ||
            StudyR411Layout.selectionWidthDp(879) != 439 ||
            StudyR411Layout.selectionWidthDp(994) != 440 ||
            StudyR411Layout.selectionWidthDp(1600) != 440)
            throw new AssertionError("Unexpected selection panel geometry");
    }
    public static void main(String[] args) {
        check();
        System.out.println("PASS: narrow fallback, wide selection panel width and bounds");
    }
}
