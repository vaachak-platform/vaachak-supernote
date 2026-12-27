/* SPDX-License-Identifier: AGPL-3.0-only */
package dev.jraghavan.inkread;

import java.util.Locale;

/** Presentation-only sizing and safe visible names. Never changes document identities. */
final class StudyR46Layout {
    private StudyR46Layout() {}

    static int contentDp(int windowDp, float scale, boolean focus) {
        return Math.max(0, windowDp - 48 - (!focus && windowDp >= 600 ? (int)(174 * scale) + 1 : 0));
    }

    static boolean paired(int contentDp, float scale) {
        return contentDp >= Math.ceil(2 * 292 * scale + 16);
    }

    static boolean settingsSplit(int contentDp, float scale) {
        return contentDp >= Math.ceil((206 + 360) * scale + 16);
    }

    /** A cover card has its own readable width; the same policy applies to all presets. */
    static int coverColumns(int contentDp, float scale) {
        return Math.max(1, Math.min(3, (int)((contentDp + 12) / (Math.ceil(230 * scale) + 12))));
    }

    static String visibleTitle(String candidate, String fileName) {
        String stem = fileName.replaceFirst("\\.[^.]+$", "");
        String value = candidate == null ? "" : candidate.trim();
        if (!value.isEmpty() && !value.equalsIgnoreCase(fileName) && !value.equalsIgnoreCase(stem)) return value;
        if (stem.matches("[0-9a-fA-F]{64}")) {
            String format = fileName.contains(".") ? fileName.substring(fileName.lastIndexOf('.') + 1).toUpperCase(Locale.ROOT) : "publication";
            return "Untitled " + format + " · " + stem.substring(0, 8);
        }
        if (stem.matches("notebook-[0-9a-fA-F-]{36}")) return "Notebook · " + stem.substring(9, 17);
        return value.isEmpty() ? stem : value;
    }
}
