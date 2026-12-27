/* SPDX-License-Identifier: AGPL-3.0-only */
package dev.jraghavan.inkread;

import java.util.*;
import java.util.function.*;

/** The production orchestration runs here. Ports model only the JNI boundary; these
 * cases do not claim that Android or PDFium actually ran on the host. */
public final class StudyR31Checks {
    private StudyR31Checks() {}
    private static void check(boolean ok) { if (!ok) throw new AssertionError("Unexpected restoration behavior"); }
    private static void reject(Runnable action) {
        try { action.run(); }
        catch (IllegalArgumentException expected) { return; }
        throw new AssertionError("Invalid evidence accepted");
    }

    private static final String SELECTED = "range:selected", WHOLE = "range:whole";
    private static final class Capture {
        int page = 3, reads, restores;
        boolean layout = true, crop;
        int fit;
        float zoom = 1f, panX, panY;
        String edition = "fixture.epub";
        final List<String> requests = new ArrayList<>();
        Function<String, String> responses = range -> SELECTED.equals(range) ? "last words" : "first last words";

        StudyEpubRange.Evidence run() {
            return StudyEpubRange.capture(edition, 3, zoom, panX, panY, crop, fit, () -> layout, () -> page,
                SELECTED, "last words", () -> { reads++; return "whole"; }, () -> { reads++; return "first last words"; },
                range -> { restores++; requests.add(range); return responses.apply(range); });
        }
    }

    public static void epubRoundTrip() {
        Capture c = new Capture();
        StudyEpubRange.Evidence pair = c.run();
        check(pair.locator.equals(WHOLE) && pair.text.equals("first last words"));
        check(c.reads == 2 && c.restores == 2 && c.requests.equals(Arrays.asList(SELECTED, WHOLE)));
    }

    public static void epubPreconditions() {
        List<Consumer<Capture>> invalid = Arrays.asList(c -> c.edition = "fixture.pdf", c -> c.crop = true,
            c -> c.fit = 1, c -> c.zoom = 2f, c -> c.panX = 1f, c -> c.panY = 1f, c -> c.page = 2,
            c -> c.layout = false);
        for (Consumer<Capture> change : invalid) {
            Capture c = new Capture(); change.accept(c); reject(c::run);
            check(c.reads == 0 && c.restores == 0);
        }
    }

    public static void epubNativeMismatch() {
        Capture selected = new Capture(); selected.responses = s -> "wrong";
        reject(selected::run); check(selected.restores == 1);
        Capture whole = new Capture(); whole.responses = s -> SELECTED.equals(s) ? "last words" : "wrong";
        reject(whole::run); check(whole.restores == 2);
        Capture empty = new Capture(); empty.responses = s -> null; reject(empty::run);
        Capture page = new Capture(); page.responses = s -> { page.page = 4; return "last words"; };
        reject(page::run); check(page.restores == 1);
        Capture stale = new Capture(); stale.responses = s -> {
            if (WHOLE.equals(s)) stale.layout = false;
            return WHOLE.equals(s) ? "first last words" : "last words";
        };
        reject(stale::run); check(stale.restores == 2);
    }

    private static String locator(int page, String text) { return "pdf-glyph-v1:" + page + ":1:5:" + text; }
    private static final class Native {
        int page = 2, calls;
        boolean noBoxes, wrongPage, wrongText, broken;
        StudySourceOverlay.Restored<List<String>> restore(String locator) {
            calls++;
            if (broken) throw new IllegalStateException("Native fixture failure");
            String[] parts = locator.split(":", 5);
            page = Integer.parseInt(parts[1]) + (wrongPage ? 1 : 0);
            return new StudySourceOverlay.Restored<>(wrongText ? "different" : parts[4],
                noBoxes ? Collections.emptyList() : Collections.singletonList("page-" + page), !noBoxes);
        }
    }

    private static Map<Integer,String> pages() {
        Map<Integer,String> map = new LinkedHashMap<>();
        map.put(2, locator(2, "first")); map.put(3, locator(3, "last: clause"));
        return map;
    }
    private static StudySourceOverlay<List<String>> open(Native n) {
        StudySourceOverlay<List<String>> cache = new StudySourceOverlay<>();
        check(cache.openPages("layout", pages(), 2, "first", 5, false, 1f, () -> n.page, n::restore));
        return cache;
    }
    private static int locatorPage(String locator) { return Integer.parseInt(locator.split(":", 5)[1]); }

    public static void pdfAdjacentRestore() {
        Native n = new Native();
        StudySourceOverlay<List<String>> cache = open(n);
        check(cache.get("layout", 2).equals(Collections.singletonList("page-2")) && n.calls == 1);
        cache.preparePage("layout", () -> n.page, StudyR31Checks::locatorPage, n::restore);
        check(n.calls == 1);
        n.page = 3;
        cache.preparePage("layout", () -> n.page, StudyR31Checks::locatorPage, n::restore);
        check(cache.get("layout", 3).equals(Collections.singletonList("page-3")) && n.calls == 2);
        n.page = 2;
        cache.preparePage("layout", () -> n.page, StudyR31Checks::locatorPage, n::restore);
        check(n.calls == 2);
        n.page = 4;
        cache.preparePage("layout", () -> n.page, StudyR31Checks::locatorPage, n::restore);
        check(n.calls == 2 && cache.get("layout", 4) == null);
        cache.preparePage("new-layout", () -> n.page, StudyR31Checks::locatorPage, n::restore);
        check(!cache.active() && n.calls == 2);
        cache.preparePage("new-layout", () -> n.page, StudyR31Checks::locatorPage, n::restore);
        check(n.calls == 2);
    }

    public static void pdfInitialRefusal() {
        StudySourceOverlay<List<String>> cache = new StudySourceOverlay<>();
        Native n = new Native();
        reject(() -> cache.openPages("layout", pages(), 2, "first", 3, false, 1f, () -> n.page, n::restore));
        reject(() -> cache.openPages("layout", pages(), 2, "first", 5, true, 1f, () -> n.page, n::restore));
        reject(() -> cache.openPages("layout", pages(), 2, "first", 5, false, 1.2f, () -> n.page, n::restore));
        reject(() -> cache.openPages("layout", pages(), 1, "first", 5, false, 1f, () -> n.page, n::restore));
        check(n.calls == 0 && !cache.active());
        n.wrongText = true;
        reject(() -> cache.openPages("layout", pages(), 2, "first", 5, false, 1f, () -> n.page, n::restore));
        n.wrongText = false; n.noBoxes = true;
        reject(() -> cache.openPages("layout", pages(), 2, "first", 5, false, 1f, () -> n.page, n::restore));
        n.noBoxes = false; n.wrongPage = true;
        reject(() -> cache.openPages("layout", pages(), 2, "first", 5, false, 1f, () -> n.page, n::restore));
        check(!cache.active() && n.calls == 3);
    }

    public static void pdfLaterRefusal() {
        List<Consumer<Native>> failures = Arrays.asList(n -> n.wrongText = true,
            n -> n.wrongPage = true, n -> n.noBoxes = true, n -> n.broken = true);
        for (Consumer<Native> fail : failures) {
            Native n = new Native(); StudySourceOverlay<List<String>> cache = open(n);
            n.page = 3; fail.accept(n);
            cache.preparePage("layout", () -> n.page, StudyR31Checks::locatorPage, n::restore);
            check(!cache.active() && cache.get("layout", 2) == null && cache.get("layout", 3) == null);
        }
        Native n = new Native(); StudySourceOverlay<List<String>> cache = open(n); n.page = 3;
        cache.preparePage("layout", () -> n.page, locator -> 4, n::restore);
        check(!cache.active() && n.calls == 1);
    }

    public static void singleRange() {
        Native n = new Native();
        StudySourceOverlay<List<String>> cache = new StudySourceOverlay<>();
        check(cache.openSingle("layout", locator(3,"fixed"), () -> n.page, n::restore));
        check(cache.get("layout", 3).equals(Collections.singletonList("page-3")));
        cache.clear();
        check(!cache.openSingle("layout", "range:epub", () -> 1,
            l -> new StudySourceOverlay.Restored<>("", Collections.emptyList(), false)));
        check(!cache.openSingle("layout", "range:epub", () -> 1,
            l -> new StudySourceOverlay.Restored<>("text", Collections.emptyList(), false)));
        check(!cache.active());
        check(cache.openSingle("layout", "range:epub", () -> 1,
            l -> new StudySourceOverlay.Restored<>("visible", Collections.singletonList("epub box"), true)));
        check(cache.get("layout", 1).equals(Collections.singletonList("epub box")));
    }

    private static final class AsyncCapture {
        final Deque<Runnable> engine = new ArrayDeque<>(), ui = new ArrayDeque<>();
        final List<String> events = new ArrayList<>();
        boolean current = true, nativeFailure, draftFailure;
        void submit() {
            StudyEpubRange.<String>submit(engine::add, ui::add, () -> current,
                () -> { events.add("capture"); if (nativeFailure) throw new IllegalArgumentException(); return new Capture().run(); },
                () -> events.add("reconcile"), result -> {
                    events.add("draft"); if (draftFailure) throw new IllegalArgumentException();
                    return result.text;
                }, value -> events.add(value), () -> events.add("failure"));
        }
        void finish() { engine.remove().run(); ui.remove().run(); }
    }

    public static void asynchronousAcceptance() {
        AsyncCapture a = new AsyncCapture();
        a.submit(); check(a.events.isEmpty() && a.ui.isEmpty());
        a.engine.remove().run();
        check(a.events.equals(Arrays.asList("capture", "reconcile")) && a.ui.size() == 1);
        a.ui.remove().run();
        check(a.events.equals(Arrays.asList("capture", "reconcile", "draft", "first last words")));
        AsyncCapture nativeFailure = new AsyncCapture(); nativeFailure.nativeFailure = true;
        nativeFailure.submit(); nativeFailure.finish();
        check(nativeFailure.events.equals(Arrays.asList("capture", "reconcile", "failure")));
        AsyncCapture draftFailure = new AsyncCapture(); draftFailure.draftFailure = true;
        draftFailure.submit(); draftFailure.finish();
        check(draftFailure.events.equals(Arrays.asList("capture", "reconcile", "draft", "failure")));
    }

    public static void asynchronousStaleness() {
        AsyncCapture invalid = new AsyncCapture(); invalid.current = false;
        invalid.submit(); check(invalid.events.isEmpty() && invalid.engine.isEmpty());
        AsyncCapture stale = new AsyncCapture(); stale.submit(); stale.engine.remove().run();
        stale.current = false; stale.ui.remove().run();
        check(stale.events.equals(Arrays.asList("capture", "reconcile")));
        AsyncCapture bad = new AsyncCapture(); bad.nativeFailure = true; bad.submit();
        bad.engine.remove().run(); bad.current = false; bad.ui.remove().run();
        check(bad.events.equals(Arrays.asList("capture", "reconcile")));
    }

    public static void main(String[] args) {
        epubRoundTrip(); epubPreconditions(); epubNativeMismatch();
        pdfAdjacentRestore(); pdfInitialRefusal(); pdfLaterRefusal(); singleRange();
        asynchronousAcceptance(); asynchronousStaleness();
        System.out.println("PASS: nine R3.1 production-orchestration regression cases (host JNI boundary fixtures)");
    }
}
