/* SPDX-License-Identifier: AGPL-3.0-only */
package dev.jraghavan.inkread;

/** Wide selection panel geometry; narrow devices preserve the original dialog. */
final class StudyR411Layout {
    private StudyR411Layout() {}
    static int selectionWidthDp(int screenWidthDp) {
        if (screenWidthDp < 720) return 0;
        return Math.min(440, screenWidthDp / 2);
    }

    /** Positive on the lower edge, negative on the upper. Use the larger clear region.
     * A long selection can span both edges. Keep a scrollable menu in that case. */
    static int signedPanelHeight(int height, float density, float first, float last) {
        int gap = (int) Math.ceil(12 * density);
        int minimum = Math.min(height, (int) Math.ceil(240 * density));
        int above = Math.max(0, Math.min(height, (int) Math.floor(first)) - gap);
        int below = Math.max(0, height - Math.max(0, (int) Math.ceil(last)) - gap);
        int available = Math.max(above, below);
        int size = Math.max(minimum, Math.min(available, (int) Math.ceil(840 * density)));
        return below >= above ? size : -size;
    }
}
