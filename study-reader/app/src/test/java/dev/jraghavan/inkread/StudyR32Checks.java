/* SPDX-License-Identifier: AGPL-3.0-only */
package dev.jraghavan.inkread;

import java.util.*;

/** Actual selection routing and overlay routing, with JNI-only responses supplied by fixtures. */
public final class StudyR32Checks {
    private StudyR32Checks() {}
    private static void check(boolean valid) {
        if (!valid) throw new AssertionError("Unexpected selection/source routing");
    }
    private static final String PDF = "pdf-glyph-v1:2:1:5:first";
    private static final String EPUB = "range:epub";
    private static final List<String> FRAGMENTS = Arrays.asList("Add selected page to excerpt", "Finish multi-page flashcard");

    private static List<String> labels(String... extra) {
        List<String> result = new ArrayList<>(FRAGMENTS);
        result.addAll(Arrays.asList(extra));
        return result;
    }

    private static final class Actions {
        final StudyExcerptMenu menu;
        final List<String> events = new ArrayList<>();
        Actions(String range) { menu = new StudyExcerptMenu(range); }
        boolean choose(String label) {
            return menu.dispatch(label, (r, done) -> events.add("fragment:" + r + ":" + done),
                    (r, step) -> events.add("pdf:" + r + ":" + step.name()),
                    (r, step) -> events.add("epub:" + r + ":" + step.name()));
        }
    }

    public static void epubMenu() {
        Actions a = new Actions(EPUB);
        List<String> expected = labels("Start continuous EPUB excerpt (to page end)",
                "Include whole intervening EPUB page", "Finish continuous EPUB excerpt (from page start)");
        check(a.menu.labels().equals(expected));
        for (String label : expected) check(a.choose(label));
        check(a.events.equals(Arrays.asList("fragment:" + EPUB + ":false", "fragment:" + EPUB + ":true",
                "epub:" + EPUB + ":START", "epub:" + EPUB + ":INTERVENING", "epub:" + EPUB + ":FINISH")));
        check(!a.choose("Start continuous PDF excerpt (to page end)") && a.events.size() == 5);
    }

    public static void pdfMenu() {
        Actions a = new Actions(PDF);
        List<String> expected = labels("Start continuous PDF excerpt (to page end)",
                "Include whole intervening PDF page", "Finish continuous PDF excerpt (from page start)");
        check(a.menu.labels().equals(expected));
        for (String label : expected) check(a.choose(label));
        check(a.events.equals(Arrays.asList("fragment:" + PDF + ":false", "fragment:" + PDF + ":true",
                "pdf:" + PDF + ":START", "pdf:" + PDF + ":INTERVENING", "pdf:" + PDF + ":FINISH")));
        check(!a.choose("Finish continuous EPUB excerpt (from page start)") && a.events.size() == 5);
    }

    public static void unofferedMenuActions() {
        Actions none = new Actions(null);
        check(none.menu.labels().isEmpty() && !none.choose(FRAGMENTS.get(0)) && none.events.isEmpty());
        Actions unknown = new Actions("unknown");
        check(unknown.menu.labels().equals(FRAGMENTS));
        List<String> mutated = unknown.menu.labels();
        mutated.clear();
        check(unknown.menu.labels().equals(FRAGMENTS));
        check(!unknown.choose("Include whole intervening EPUB page"));
        check(!unknown.choose("Include whole intervening PDF page"));
        check(!unknown.choose(null) && unknown.events.isEmpty());
        check(unknown.choose(FRAGMENTS.get(1)) && unknown.events.equals(Collections.singletonList("fragment:unknown:true")));
    }

    private static final class Route {
        final StudySourceOverlay<List<String>> overlay = new StudySourceOverlay<>();
        final List<String> events = new ArrayList<>();
        int page = 0, pageCount = 5;
        boolean crop, malformed, wrongPage, emptyReflow, failNative, pinResult = true;
        float zoom = 1f;
        boolean open(String path, String target) {
            return overlay.openTarget("layout",path,target,pageCount,crop,zoom,() -> page,
                p -> {
                    events.add("jump-page:" + p);
                    page = wrongPage ? p + 1 : p;
                },
                pin -> { events.add("jump-pin:" + pin); return pinResult; },
                locator -> {
                    events.add("fixed:" + locator);
                    if (failNative) throw new IllegalStateException("fixture failure");
                    page = wrongPage ? 3 : 2;
                    return new StudySourceOverlay.Restored<>("first",Collections.singletonList("fixed-box"),true);
                },
                locator -> {
                    events.add("reflow:" + locator);
                    if (failNative) throw new IllegalStateException("fixture failure");
                    page = 1;
                    return new StudySourceOverlay.Restored<>("visible",emptyReflow ? Collections.emptyList() : Collections.singletonList("epub-box"),!emptyReflow);
                },
                locator -> {
                    events.add("decode:" + locator);
                    if (malformed) throw new IllegalArgumentException("fixture decode failure");
                    Map<Integer,String> map = new LinkedHashMap<>();
                    map.put(2,PDF);
                    map.put(3,"pdf-glyph-v1:3:1:5:second");
                    return new StudySourceOverlay.Pages(map,2,"first");
                });
        }
        void seed() {
            overlay.begin("layout",Collections.emptyMap());
            overlay.remember("layout",0,Collections.singletonList("old"));
        }
    }

    public static void pdfMultiAndSingle() {
        Route r = new Route();
        r.seed();
        check(r.open("fixture.pdf","pages-v1:encoded"));
        check(r.events.equals(Arrays.asList("decode:pages-v1:encoded","fixed:"+PDF)));
        check(r.overlay.get("layout",0)==null && r.overlay.get("layout",2).equals(Collections.singletonList("fixed-box")));
        check(r.overlay.locator("layout",3).equals("pdf-glyph-v1:3:1:5:second"));
        r.events.clear();
        check(r.open("fixture.pdf",PDF));
        check(r.events.equals(Collections.singletonList("fixed:"+PDF)));
        check(r.overlay.locator("layout",3)==null && r.overlay.get("layout",2)!=null);
    }

    public static void pdfPageRefusals() {
        Route r = new Route();
        r.seed();
        check(r.open("fixture.pdf","pdf-page:4") && r.page==4 && !r.overlay.active());
        check(r.events.equals(Collections.singletonList("jump-page:4")));
        r.events.clear();
        for (String invalid : Arrays.asList("pdf-page:-1","pdf-page:5","pdf-page:invalid","pdf-page:999999999999")) {
            r.seed();
            check(!r.open("fixture.pdf",invalid) && !r.overlay.active() && r.events.isEmpty());
        }
        r.wrongPage=true;
        check(!r.open("fixture.pdf","pdf-page:2") && r.events.equals(Collections.singletonList("jump-page:2")));
    }

    public static void epubNativeRouting() {
        Route r = new Route();
        r.seed();
        check(r.open("fixture.epub","pin:original") && !r.overlay.active());
        check(r.events.equals(Collections.singletonList("jump-pin:original")));
        r.events.clear();
        check(r.open("fixture.epub",EPUB));
        check(r.events.equals(Collections.singletonList("reflow:"+EPUB)));
        check(r.overlay.get("layout",1).equals(Collections.singletonList("epub-box")));
        r.events.clear();
        r.emptyReflow=true;
        check(r.open("fixture.epub",EPUB) && !r.overlay.active());
        check(r.events.equals(Arrays.asList("reflow:"+EPUB,"jump-pin:"+EPUB)));
        r.events.clear();
        r.pinResult=false;
        check(!r.open("fixture.epub",EPUB) && !r.overlay.active());
        check(r.events.equals(Arrays.asList("reflow:"+EPUB,"jump-pin:"+EPUB)));
    }

    public static void wrongFormatOrAbsent() {
        Route r = new Route();
        for (String[] choice : new String[][]{{"fixture.pdf",EPUB},{"fixture.pdf","pin:original"},
                {"fixture.epub",PDF},{"fixture.epub","pages-v1:encoded"},{"fixture.epub","pdf-page:2"},
                {"fixture.txt",PDF},{"fixture.epub","unknown"},{"fixture.pdf",null}}) {
            r.seed();
            check(!r.open(choice[0],choice[1]) && !r.overlay.active() && r.events.isEmpty());
        }
    }

    public static void rejectedRestoration() {
        Route r = new Route();
        r.seed(); r.malformed=true;
        check(!r.open("fixture.pdf","pages-v1:malformed") && !r.overlay.active());
        check(r.events.equals(Collections.singletonList("decode:pages-v1:malformed")));
        r.events.clear(); r.malformed=false; r.crop=true;
        check(!r.open("fixture.pdf","pages-v1:encoded") && !r.overlay.active());
        check(r.events.equals(Collections.singletonList("decode:pages-v1:encoded")));
        r.events.clear(); r.crop=false; r.failNative=true;
        check(!r.open("fixture.pdf",PDF) && !r.overlay.active());
        check(r.events.equals(Collections.singletonList("fixed:"+PDF)));
        r.events.clear();
        check(!r.open("fixture.epub",EPUB) && !r.overlay.active());
        check(r.events.equals(Collections.singletonList("reflow:"+EPUB)));
    }

    public static void main(String[] args) {
        epubMenu(); pdfMenu(); unofferedMenuActions(); pdfMultiAndSingle();
        pdfPageRefusals(); epubNativeRouting(); wrongFormatOrAbsent(); rejectedRestoration();
        System.out.println("PASS: eight R3.2 selection-menu and source-route production regression cases");
    }
}
