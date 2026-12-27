/* SPDX-License-Identifier: AGPL-3.0-only */
package dev.jraghavan.inkread;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

/** Pure presentation rules for the approved navigation and catalog. No document or ink writes. */
final class StudyR4Presentation {
    enum Destination {
        TODAY("Today", "Home"), LIBRARY("Library", "Library"), NOTES("Notes", "Notebooks"),
        TUTOR("Tutor", "Tutor"), PRACTICE("Practice", "Practice"), SETTINGS("Settings", "Settings");
        final String label;
        final String route;
        Destination(String label, String route) {
            this.label = label;
            this.route = route;
        }
    }

    static final List<Destination> DESTINATIONS =
            Collections.unmodifiableList(Arrays.asList(Destination.values()));

    static Destination destination(String route) {
        switch (route) {
            case "Home": return Destination.TODAY;
            case "Library": case "Document details": case "Collections": return Destination.LIBRARY;
            case "Notebooks": case "Notebook details": case "Text notes and highlights": return Destination.NOTES;
            case "Tutor": case "Curriculum": case "Planner": case "Evidence":
            case "Diagnostic history": return Destination.TUTOR;
            case "Practice": case "Flashcards": case "Question bank": case "Exams":
            case "Results": return Destination.PRACTICE;
            case "Settings": return Destination.SETTINGS;
            default: throw new IllegalArgumentException("Unknown Study route");
        }
    }

    static String heading(String route) {
        if ("Home".equals(route)) return Destination.TODAY.label;
        if ("Notebooks".equals(route)) return Destination.NOTES.label;
        return route;
    }

    static String parent(String route) {
        if ("Document details".equals(route) || "Collections".equals(route)) return "Library";
        if ("Notebook details".equals(route) || "Text notes and highlights".equals(route)) return "Notebooks";
        String primary = destination(route).route;
        return primary.equals(route) ? "Home" : primary;
    }

    enum TextPreset {
        STANDARD("Standard", 1f), LARGE("Large", 1.1f), EXTRA_LARGE("Extra Large", 1.2f);
        final String label;
        final float multiplier;
        TextPreset(String label, float multiplier) {
            this.label = label;
            this.multiplier = multiplier;
        }
    }

    static TextPreset textPreset(String setting, boolean legacyExtra) {
        if (setting != null) {
            for (TextPreset preset : TextPreset.values()) {
                if (preset.name().equals(setting)) return preset;
            }
        }
        return legacyExtra ? TextPreset.EXTRA_LARGE : TextPreset.STANDARD;
    }

    /** Only presentation metadata; a catalog lookup can never open a path. */
    static final class Document {
        final String id, title, author, format;
        final long opened;
        Document(String id, String title, String author, String format, long opened) {
            this.id = Objects.requireNonNull(id);
            this.title = Objects.requireNonNull(title);
            this.author = author == null ? "" : author;
            this.format = Objects.requireNonNull(format);
            this.opened = opened;
        }
    }

    static List<Document> catalog(List<Document> documents, String query, String format,
                                  boolean recent, java.util.Set<String> members) {
        String term = query.trim().toLowerCase(Locale.ROOT);
        List<Document> result = new ArrayList<>();
        for (Document item : documents) {
            if (members != null && !members.contains(item.id)) continue;
            if (!"All".equals(format) && !item.format.equalsIgnoreCase(format)) continue;
            if (item.title.toLowerCase(Locale.ROOT).contains(term)
                    || item.author.toLowerCase(Locale.ROOT).contains(term)) result.add(item);
        }
        Comparator<Document> titleOrder = Comparator
                .comparing((Document item) -> item.title.toLowerCase(Locale.ROOT))
                .thenComparing(item -> item.id);
        if (recent) titleOrder = Comparator.comparingLong((Document item) -> item.opened)
                .reversed().thenComparing(titleOrder);
        result.sort(titleOrder);
        return result;
    }

    /** Collection labels are not directory names; reject empty/oversized/control characters. */
    static String collectionName(String input) {
        String name = input.trim();
        if (name.isEmpty() || name.length() > 100 || name.codePoints().anyMatch(Character::isISOControl))
            throw new IllegalArgumentException("Enter a collection name (1–100 characters)");
        return name;
    }

    static int gridColumns(int bodyWidthDp, TextPreset preset) {
        return bodyWidthDp >= (int) (560 * preset.multiplier) ? 2 : 1;
    }

    static int selectedCount(String count, int available, int maximum) {
        int result;
        try {
            result = Integer.parseInt(count.trim());
        } catch (NumberFormatException invalid) {
            throw new IllegalArgumentException("Enter a valid question count", invalid);
        }
        if (result < 1 || result > Math.min(available, maximum))
            throw new IllegalArgumentException("Question count outside available range");
        return result;
    }

    static String examStatus(boolean answered, boolean flagged) {
        if (flagged) return answered ? "Answered · flagged" : "Unanswered · flagged";
        return answered ? "Answered" : "Unanswered";
    }

    static String interval(int days, long deltaMillis) {
        if (days > 0) return days == 1 ? "1 day" : days + " days";
        if (deltaMillis <= 0) throw new IllegalArgumentException("Invalid review interval");
        long minutes = (deltaMillis + 59_999) / 60_000;
        return minutes == 1 ? "1 min" : minutes + " min";
    }

    /** Touch-target minima are rounded upward, never truncated at fractional density. */
    static int minimumTargetPx(int dp, float density) { return (int) Math.ceil(dp * (double) density); }

    private StudyR4Presentation() {}

    static String quantity(int count, String unit) {
        return count + " " + unit + (count == 1 ? "" : "s");
    }

    // Space between text rows on the wide catalog and Tutor screens only.
    static int topInset(String page, boolean grid, int widthDp, float scale) {
        if (widthDp < 720 || scale > 1f) return 9;
        if ("Tutor".equals(page)) return 7;
        if ("Library".equals(page)) return grid ? 5 : 8;
        return 9;
    }
    static int bottomInset(int top) {
        if (top == 9) return 8;
        return top == 8 ? 6 : 5;
    }
}
