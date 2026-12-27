/* SPDX-License-Identifier: AGPL-3.0-only */
package dev.jraghavan.inkread;

import java.nio.charset.StandardCharsets;
import java.util.concurrent.Executor;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.IntSupplier;
import java.util.function.Supplier;

/** Evidence checks for the exact canonical native EPUB pin pair. No inferred glyphs or layout. */
public final class StudyEpubRange {
    private StudyEpubRange() {}
    private static void require(boolean ok) {
        if (!ok) throw new IllegalArgumentException("Invalid EPUB range evidence");
    }
    private static final class Cursor {
        final String value;
        int at;
        Cursor(String value) {
            require(value != null && StandardCharsets.UTF_8.newEncoder().canEncode(value) && value.getBytes(StandardCharsets.UTF_8).length <= 8192);
            this.value = value;
        }
        void take(String token) {
            require(value.startsWith(token, at));
            at += token.length();
        }
        int number() {
            int start = at;
            while (at < value.length() && value.charAt(at) >= '0' && value.charAt(at) <= '9') at++;
            require(at > start && at - start <= 10 && (at == start + 1 || value.charAt(start) != '0'));
            return Integer.parseInt(value.substring(start, at));
        }
        // Retain the exact native JSON string token for chapter identity. It is not displayed.
        String string() {
            int start = at;
            take("\"");
            while (at < value.length()) {
                char c = value.charAt(at++);
                if (c == '"') {
                    require(at > start + 2);
                    return value.substring(start, at);
                }
                require(c >= 32);
                if (c == '\\') {
                    require(at < value.length());
                    char escape = value.charAt(at++);
                    if (escape == 'u') {
                        require(at + 4 <= value.length());
                        for (int i = 0; i < 4; i++) require("0123456789abcdefABCDEF".indexOf(value.charAt(at++)) >= 0);
                    } else require("\"\\/bfnrt".indexOf(escape) >= 0);
                }
            }
            throw new IllegalArgumentException("Truncated native chapter identity");
        }
    }
    private static final class Pin {
        final int chapter, offset, block;
        final String chapterId;
        Pin(Cursor c) {
            c.take("{\"chapter_index\":");
            chapter = c.number();
            c.take(",\"chapter_id\":");
            chapterId = c.string();
            c.take(",\"chapter_start\":0,\"chapter_end\":2147483647,\"node_position\":0,\"text_offset\":");
            offset = c.number();
            c.take(",\"xpath\":[");
            block = c.number();
            c.take("]}");
        }
        boolean sameChapter(Pin other) {
            return chapter == other.chapter && chapterId.equals(other.chapterId);
        }
        boolean same(Pin other) {
            return sameChapter(other) && offset == other.offset && block == other.block;
        }
        boolean atOrBefore(Pin other) {
            return sameChapter(other) && offset <= other.offset && block <= other.block;
        }
    }
    private static final class Span {
        final Pin first, last;
        Span(String locator) {
            Cursor c = new Cursor(locator);
            c.take("range:{\"start\":");
            first = new Pin(c);
            c.take(",\"end\":");
            last = new Pin(c);
            c.take("}");
            require(c.at == locator.length() && first.atOrBefore(last));
        }
    }
    public static boolean validSelection(String locator) {
        try { new Span(locator); return true; }
        catch (IllegalArgumentException error) { return false; }
    }
    static final class Evidence {
        final String locator, text;
        Evidence(String locator, String text) { this.locator = locator; this.text = text; }
    }
    private static void text(String value) {
        require(value != null && !value.isEmpty() && value.equals(value.trim()) &&
                value.indexOf(0) < 0 && StandardCharsets.UTF_8.newEncoder().canEncode(value) &&
                value.getBytes(StandardCharsets.UTF_8).length <= 4096);
    }
    /** Verify the native selected and whole-page ranges against the same actual viewport.
     * Text passed by the adapter is normalized with the reader's existing Kotlin trim semantics.
     * A null restored value denotes an empty native selection. Native exceptions propagate to
     * the reader's existing error/repaint path; no draft or handwriting is mutated here. */
    static Evidence capture(String edition, int targetPage, float zoom, float panX, float panY,
                            boolean cropAuto, int fit, BooleanSupplier currentLayout,
                            IntSupplier page, String selected, String selectedText,
                            Supplier<String> wholePins, Supplier<String> wholeText,
                            Function<String, String> restore) {
        require(edition.endsWith(".epub") && currentLayout.getAsBoolean());
        require(!cropAuto && fit == 0 && zoom == 1f && panX == 0f && panY == 0f
                && page.getAsInt() == targetPage);
        String whole = "range:" + wholePins.get();
        String full = wholeText.get();
        // The native round trip must reconstruct both exact texts on the captured page.
        require(selectedText.equals(restore.apply(selected)) && page.getAsInt() == targetPage);
        require(full.equals(restore.apply(whole)) && page.getAsInt() == targetPage);
        require(currentLayout.getAsBoolean());
        return new Evidence(whole, full);
    }

    /** Run engine evidence capture and UI-only draft mutation as two explicit stages.
     * Recheck identity after the engine operation and before mutating the draft.
     * No success/failure UI is sent back to a stale reader. */
    static <T> void submit(Executor engine, Executor ui, BooleanSupplier current,
                           Supplier<Evidence> capture, Runnable reconcile,
                           Function<Evidence, T> draft, Consumer<T> success, Runnable failure) {
        if (!current.getAsBoolean()) return;
        engine.execute(() -> {
            Evidence evidence = null;
            try {
                evidence = capture.get();
            } catch (RuntimeException rejected) {
                // Invalid native evidence must not modify the draft.
            }
            reconcile.run();
            Evidence verified = evidence;
            ui.execute(() -> {
                if (!current.getAsBoolean()) return;
                if (verified == null) {
                    failure.run();
                    return;
                }
                T result;
                try {
                    result = draft.apply(verified);
                } catch (RuntimeException rejected) {
                    failure.run();
                    return;
                }
                success.accept(result);
            });
        });
    }

    /** Each selection and whole page must already have been verified by native capture/restore. */
    static Evidence accept(String step, String selected, String selectedText, String whole, String wholeText) {
        text(selectedText); text(wholeText);
        Span full = new Span(whole), part = new Span(selected);
        require(full.first.atOrBefore(part.first) && part.last.atOrBefore(full.last));
        switch (step) {
            case "START":
                require(part.last.same(full.last) && wholeText.endsWith(selectedText));
                return new Evidence(selected, selectedText);
            case "INTERVENING":
                return new Evidence(whole, wholeText);
            case "FINISH":
                require(part.first.same(full.first) && wholeText.startsWith(selectedText));
                return new Evidence(selected, selectedText);
            default:
                throw new IllegalArgumentException("Unknown capture step");
        }
    }
    /** Page numbers are checked separately; reject overlapping or reversed native source pins. */
    static void next(String previousWhole, String nextWhole) {
        Span a = new Span(previousWhole), b = new Span(nextWhole);
        if (a.last.sameChapter(b.first)) {
            require(a.last.offset < b.first.offset && a.last.block <= b.first.block);
        } else {
            require((long) a.last.chapter + 1 == b.first.chapter && !a.last.chapterId.equals(b.first.chapterId));
        }
    }
}
