/* SPDX-License-Identifier: AGPL-3.0-only */
package dev.jraghavan.inkread;

import java.util.ArrayDeque;
import java.util.Queue;

/** Production coordinator execution at its UI scheduling boundary; not an Android test. */
final class StudyPaletteLifecycleChecks {
    private static void require(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }

    private static final class Host implements PaletteLayoutLifecycle.Bridge {
        Runnable listener;
        final Queue<Runnable> queue = new ArrayDeque<>();
        boolean attached = true, valid, inLayout;
        int additions, settled;
        final PaletteLayoutLifecycle lifecycle = new PaletteLayoutLifecycle(this);

        public void awaitNonEmptyLayout(Runnable r) { listener = r; }
        public void post(Runnable r) { queue.add(r); }
        public boolean attached() { return attached; }
        public boolean ready() { return valid && !inLayout; }
        public void reattach() {
            require(!inLayout && attached && valid, "Unsafe EPD re-add");
            additions++;
            valid = false; // No stale geometry may be accepted after reattachment.
        }
        void layout(boolean nonEmpty) {
            valid = nonEmpty;
            inLayout = true;
            if (nonEmpty && listener != null) {
                Runnable r = listener;
                listener = null;
                r.run();
            }
            inLayout = false;
        }
        void drain() { while (!queue.isEmpty()) queue.remove().run(); }
        void settle() {
            require(attached && valid && !inLayout, "Settlement before actual layout");
            settled++;
        }
    }

    static void traversalAndFreshGeometry() {
        Host h = new Host();
        h.lifecycle.reattachAndSettle(h::settle);
        h.layout(true);
        require(h.additions == 0 && h.settled == 0, "Mutation in traversal");
        h.drain();
        require(h.additions == 1 && h.settled == 0, "Settled before re-added layout");
        h.layout(false); h.drain();
        require(h.settled == 0, "Empty bounds accepted");
        h.layout(true); h.drain();
        require(h.settled == 1, "Did not settle after fresh bounds");
    }

    static void invalidationRetries() {
        Host h = new Host();
        h.lifecycle.afterLayout(h::settle);
        h.layout(true); h.valid = false; h.drain();
        require(h.settled == 0 && h.listener != null, "Invalidated bounds accepted");
        h.layout(true); h.drain();
        require(h.settled == 1, "Retry lost");
    }

    static void newerRequestWins() {
        Host h = new Host();
        h.lifecycle.reattachAndSettle(() -> { throw new AssertionError("Stale callback"); });
        h.layout(true);
        h.lifecycle.reattachAndSettle(h::settle);
        h.drain();
        require(h.additions == 0, "Stale reattachment");
        h.layout(true); h.drain(); h.layout(true); h.drain();
        require(h.additions == 1 && h.settled == 1, "Newest request lost");
    }

    static void detachedRequestIgnored() {
        Host h = new Host();
        h.lifecycle.reattachAndSettle(h::settle);
        h.layout(true); h.attached = false; h.drain();
        require(h.additions == 0 && h.settled == 0, "Detached host mutated");
    }

    static void repeatedTransitions() {
        Host h = new Host();
        for (int i = 0; i < 8; i++) {
            h.lifecycle.reattachAndSettle(h::settle);
            h.layout(true); h.drain(); h.layout(true); h.drain();
        }
        require(h.settled == 8 && h.additions == 8, "Lost repeated transition");
    }

    public static void main(String[] args) {
        traversalAndFreshGeometry();
        invalidationRetries();
        newerRequestWins();
        detachedRequestIgnored();
        repeatedTransitions();
        System.out.println("PASS: five production palette scheduling checks (simulated UI bridge)");
    }
}
