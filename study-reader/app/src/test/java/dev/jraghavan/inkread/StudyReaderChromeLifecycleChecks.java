/* SPDX-License-Identifier: AGPL-3.0-only */
package dev.jraghavan.inkread;

public final class StudyReaderChromeLifecycleChecks {
    private static void require(boolean value) {
        if (!value) throw new AssertionError("Reader display lifecycle contract failed");
    }

    static void initialAndModal() {
        ReaderChromeLifecycle state = new ReaderChromeLifecycle();
        require(!state.penWritable(true));
        require(!state.resume());
        require(state.penWritable(true) && !state.penWritable(false));
        long first = state.revision();
        require(state.controlsChanged(true));
        require(!state.isCurrent(first) && !state.penWritable(true));
        long opened = state.revision();
        require(!state.controlsChanged(true) && state.isCurrent(opened));
        require(state.controlsChanged(false));
        require(!state.isCurrent(opened) && state.penWritable(true));
        require(!state.controlsChanged(false));
    }

    static void actualFocusCycle() {
        ReaderChromeLifecycle state = new ReaderChromeLifecycle();
        state.resume();
        long first = state.revision();
        require(!state.focusChanged(true));
        require(!state.focusChanged(false));
        require(!state.isCurrent(first));
        require(state.focusChanged(true));
        require(!state.focusChanged(true));
        require(state.isCurrent(state.revision()));
        require(state.controlsChanged(true));
        require(!state.focusChanged(false));
        require(state.focusChanged(true));
        require(!state.penWritable(true));
    }

    static void pauseAndDismiss() {
        ReaderChromeLifecycle state = new ReaderChromeLifecycle();
        state.resume();
        state.controlsChanged(true);
        long open = state.revision();
        state.pause();
        require(!state.controlsChanged(false));
        require(!state.isCurrent(open) && !state.penWritable(true));
        require(!state.focusChanged(true));
        require(state.resume());
        require(state.penWritable(true) && !state.focusChanged(true));
    }

    /** Exercise the exact production orchestration called by ReaderActivity, not a hand-coded
     * simulation of the caller's foreground gating. The callback represents UI synchronization. */
    static void paletteSyncDuringPause() {
        ReaderChromeLifecycle state = new ReaderChromeLifecycle();
        boolean[] blocked = {false};
        int[] syncs = {0};
        Runnable hide = () -> {
            require(!state.penWritable(true)); // transition recorded before callback
            blocked[0] = true;
            syncs[0]++;
        };
        Runnable restore = () -> {
            blocked[0] = false;
            syncs[0]++;
        };
        state.resume();
        require(state.controlsChangedAndSyncPalette(true, hide));
        require(blocked[0] && syncs[0] == 1);
        long open = state.revision();
        state.pause();
        long paused = state.revision();
        // A paused dismiss is a real modal transition but must not trigger foreground recovery.
        require(!state.controlsChangedAndSyncPalette(false, restore));
        require(!blocked[0] && syncs[0] == 2);
        require(state.revision() != paused && !state.isCurrent(open) && !state.penWritable(true));
        require(state.resume() && state.penWritable(true) && !blocked[0]);
        require(state.controlsChangedAndSyncPalette(true, hide));
        require(blocked[0] && syncs[0] == 3);
        require(state.controlsChangedAndSyncPalette(false, () -> {
            require(state.penWritable(true));
            restore.run();
        }));
        require(!blocked[0] && syncs[0] == 4);
        // An idempotent modal notification still synchronizes UI but cannot queue another repaint.
        require(!state.controlsChangedAndSyncPalette(false, restore));
        require(!blocked[0] && syncs[0] == 5);
    }

    static void rapidTransitions() {
        ReaderChromeLifecycle state = new ReaderChromeLifecycle();
        state.resume();
        for (int i = 0; i < 100; ++i) {
            long before = state.revision();
            require(state.controlsChanged(true));
            long during = state.revision();
            require(state.controlsChanged(false));
            require(!state.isCurrent(before) && !state.isCurrent(during));
            require(state.isCurrent(state.revision()));
        }
    }

    private static final class Recovery implements ReaderChromeLifecycle.Recovery {
        final java.util.ArrayDeque<Runnable> ui = new java.util.ArrayDeque<>();
        final java.util.ArrayDeque<Runnable> engine = new java.util.ArrayDeque<>();
        boolean available = true;
        boolean busy;
        boolean hasDocument = true;
        long stylus;
        int rebuilt;
        @Override public boolean available() { return available; }
        @Override public boolean busy() { return busy; }
        @Override public long stylusVersion() { return stylus; }
        @Override public boolean hasDocument() { return hasDocument; }
        @Override public void postUi(Runnable action, long delayMillis) {
            require(delayMillis == 100 || delayMillis == 0);
            ui.add(action);
        }
        @Override public void postEngine(Runnable action) { engine.add(action); }
        @Override public void rebuildCurrentPage() { rebuilt++; }
    }

    static void actualRecoveryScheduling() {
        ReaderChromeLifecycle state = new ReaderChromeLifecycle();
        Recovery bridge = new Recovery();
        state.resume();
        long ticket = state.revision();
        bridge.busy = true;
        state.repaintWhenIdle(ticket, bridge);
        require(bridge.engine.isEmpty() && bridge.ui.size() == 1);
        bridge.busy = false;
        bridge.ui.remove().run();
        require(bridge.engine.size() == 1);
        bridge.stylus++;
        bridge.engine.remove().run();
        require(bridge.rebuilt == 0 && bridge.ui.size() == 1);
        bridge.ui.remove().run();
        bridge.engine.remove().run();
        require(bridge.rebuilt == 1);
        state.repaintWhenIdle(ticket, bridge);
        state.controlsChanged(true);
        bridge.engine.remove().run();
        require(bridge.rebuilt == 1);
        state.repaintWhenIdle(ticket, bridge);
        require(bridge.engine.isEmpty());
        ticket = state.revision();
        bridge.available = false;
        state.repaintWhenIdle(ticket, bridge);
        require(bridge.engine.isEmpty());
        bridge.available = true;
        bridge.hasDocument = false;
        state.repaintWhenIdle(ticket, bridge);
        bridge.engine.remove().run();
        require(bridge.rebuilt == 1);
        bridge.hasDocument = true;
        state.repaintWhenIdle(ticket, bridge);
        bridge.engine.remove().run();
        require(bridge.rebuilt == 2);
    }

    public static void main(String[] args) {
        initialAndModal(); actualFocusCycle(); pauseAndDismiss(); paletteSyncDuringPause(); rapidTransitions(); actualRecoveryScheduling();
        System.out.println("PASS: six production reader chrome lifecycle groups, including 100 modal transitions");
    }
}
