/* SPDX-License-Identifier: AGPL-3.0-only */
package dev.jraghavan.inkread;

import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.function.IntSupplier;
import java.util.function.IntConsumer;
import java.util.function.Predicate;
import java.util.function.ToIntFunction;

/** Engine-thread cache of validated source boxes, never stored as handwriting. */
final class StudySourceOverlay<T> {
    private Object identity;
    private final Map<Integer, String> locators = new HashMap<>();
    private final Map<Integer, T> boxes = new HashMap<>();

    void begin(Object key, Map<Integer, String> pages) {
        if (key == null || pages.size() > 8 ||
                pages.entrySet().stream().anyMatch(e -> e.getKey() < 0 || e.getValue().isEmpty()))
            throw new IllegalArgumentException("Invalid source overlay");
        clear();
        identity = key;
        locators.putAll(pages);
    }
    private boolean current(Object key) {
        if (!Objects.equals(identity, key) || identity == null) {
            clear();
            return false;
        }
        return true;
    }
    String locator(Object key, int page) { return current(key) ? locators.get(page) : null; }
    T get(Object key, int page) { return current(key) ? boxes.get(page) : null; }
    void remember(Object key, int page, T value) {
        if (!current(key) || page < 0 || value == null || (!boxes.containsKey(page) && boxes.size() >= 8))
            throw new IllegalArgumentException("Invalid source boxes");
        boxes.put(page, value);
    }
    /** The native boundary supplies decoded selection text and boxes. The cache owns
     * the page/locator validation, so it cannot paint a range on a different page. */
    static final class Restored<T> {
        final String text;
        final T boxes;
        final boolean hasBoxes;
        Restored(String text, T boxes, boolean hasBoxes) {
            this.text = text;
            this.boxes = boxes;
            this.hasBoxes = hasBoxes;
        }
    }

    private static void require(boolean valid) {
        if (!valid) throw new IllegalArgumentException("Invalid source restoration");
    }

    /** Adapter output from the existing canonical pages-v1 decoder. */
    static final class Pages {
        final Map<Integer, String> locators;
        final int firstPage;
        final String firstText;
        Pages(Map<Integer, String> locators, int firstPage, String firstText) {
            this.locators = locators;
            this.firstPage = firstPage;
            this.firstText = firstText;
        }
    }

    /** Navigate only the explicitly selected edition's supported source type.
     * Preserve exact PDF first-page restore and EPUB range-first/pin-fallback
     * behavior. Any unreadable target fails closed without leaving old boxes. */
    boolean openTarget(Object key, String path, String target, int pageCount, boolean cropAuto,
                       float zoom, IntSupplier currentPage, IntConsumer jumpPage,
                       Predicate<String> jumpPin, Function<String, Restored<T>> fixed,
                       Function<String, Restored<T>> reflow, Function<String, Pages> decodePages) {
        clear();
        if (target == null) return false;
        try {
            if (path.endsWith(".pdf")) {
                if (target.startsWith("pages-v1:")) {
                    Pages pages = decodePages.apply(target);
                    return openPages(key, pages.locators, pages.firstPage, pages.firstText, pageCount,
                            cropAuto, zoom, currentPage, fixed);
                }
                if (target.startsWith("pdf-glyph-v1:")) {
                    return openSingle(key, target, currentPage, fixed);
                }
                if (target.startsWith("pdf-page:")) {
                    int page = Integer.parseInt(target.substring("pdf-page:".length()));
                    require(page >= 0 && page < pageCount);
                    jumpPage.accept(page);
                    return currentPage.getAsInt() == page;
                }
            } else if (path.endsWith(".epub")) {
                if (target.startsWith("pin:")) {
                    return jumpPin.test(target.substring("pin:".length()));
                }
                if (target.startsWith("range:")) {
                    return openSingle(key, target, currentPage, reflow) || jumpPin.test(target);
                }
            }
            return false;
        } catch (RuntimeException rejected) {
            clear();
            return false;
        }
    }

    /** First segment of an already canonically decoded multi-page PDF excerpt. */
    boolean openPages(Object key, Map<Integer, String> pages, int firstPage, String firstText,
                      int pageCount, boolean cropAuto, float zoom,
                      IntSupplier currentPage, Function<String, Restored<T>> restore) {
        require(!cropAuto && zoom == 1f && pages.size() >= 2 && pages.containsKey(firstPage));
        require(pages.keySet().stream().allMatch(page -> page >= 0 && page < pageCount));
        Restored<T> first = restore.apply(pages.get(firstPage));
        require(firstText.equals(first.text) && first.hasBoxes && currentPage.getAsInt() == firstPage);
        begin(key, pages);
        remember(key, firstPage, first.boxes);
        return true;
    }

    /** A single page PDF glyph range or EPUB pin pair; never persist these boxes as ink. */
    boolean openSingle(Object key, String locator, IntSupplier currentPage,
                       Function<String, Restored<T>> restore) {
        Restored<T> result = restore.apply(locator);
        if (result.text.isEmpty() || !result.hasBoxes) return false;
        begin(key, java.util.Collections.emptyMap());
        remember(key, currentPage.getAsInt(), result.boxes);
        return true;
    }

    /** Only restore the segment for the actual current page, on an unchanged layout. */
    void preparePage(Object key, IntSupplier currentPage, ToIntFunction<String> locatorPage,
                     Function<String, Restored<T>> restore) {
        if (!active()) return;
        int page = currentPage.getAsInt();
        if (get(key, page) != null) return;
        String locator = locator(key, page);
        if (locator == null) return;
        try {
            require(locatorPage.applyAsInt(locator) == page);
            Restored<T> result = restore.apply(locator);
            require(currentPage.getAsInt() == page && result.hasBoxes &&
                    result.text.equals(locator.split(":", 5)[4]));
            remember(key, page, result.boxes);
        } catch (RuntimeException invalid) {
            clear();
        }
    }

    boolean active() { return identity != null; }
    void clear() {
        identity = null;
        locators.clear();
        boxes.clear();
    }
}
