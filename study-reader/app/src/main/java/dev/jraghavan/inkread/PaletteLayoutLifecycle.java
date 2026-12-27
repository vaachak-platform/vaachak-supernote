/* SPDX-License-Identifier: AGPL-3.0-only */
package dev.jraghavan.inkread;

/** Coordinates measured and posted UI work; the bridge is the actual palette view hierarchy. */
final class PaletteLayoutLifecycle {
    interface Bridge {
        void awaitNonEmptyLayout(Runnable measured);
        void post(Runnable work);
        boolean attached();
        boolean ready();
        void reattach();
    }

    private final Bridge bridge;
    private long revision;

    PaletteLayoutLifecycle(Bridge bridge) {
        this.bridge = bridge;
    }

    void afterLayout(Runnable action) {
        await(++revision, action);
    }

    private void await(long stamp, Runnable action) {
        bridge.awaitNonEmptyLayout(() -> bridge.post(() -> {
            if (stamp != revision || !bridge.attached()) return;
            if (!bridge.ready()) await(stamp, action);
            else action.run();
        }));
    }

    /** Re-add for EPD repaint outside traversal; settle only after fresh attached geometry. */
    void reattachAndSettle(Runnable settled) {
        afterLayout(() -> {
            bridge.reattach();
            afterLayout(settled);
        });
    }
}
