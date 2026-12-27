/* SPDX-License-Identifier: AGPL-3.0-only */
package dev.jraghavan.inkread;

/** Invalidates stale chrome redraws across modal, focus and foreground transitions. */
final class ReaderChromeLifecycle {
    private boolean foreground;
    private boolean controls;
    private boolean recover;
    private long revision;

    synchronized boolean resume() {
        foreground = true;
        boolean repaint = recover;
        recover = false;
        return repaint;
    }

    synchronized void pause() {
        foreground = false;
        recover = true;
        revision++;
    }

    synchronized boolean focusChanged(boolean focused) {
        if (!focused) {
            recover = true;
            revision++;
            return false;
        }
        if (!foreground || !recover) return false;
        recover = false;
        revision++;
        return true;
    }

    synchronized boolean controlsChanged(boolean showing) {
        if (controls == showing) return false;
        controls = showing;
        revision++;
        return foreground;
    }

    /**
     * The return value of controlsChanged permits foreground recovery, not visibility changes.
     * Always synchronize the real palette with the delivered modal event, including a close
     * during pause. Record the transition first to invalidate stale engine recovery tickets.
     */
    boolean controlsChangedAndSyncPalette(boolean showing, Runnable syncPalette) {
        boolean recoverForeground = controlsChanged(showing);
        syncPalette.run();
        return recoverForeground;
    }

    synchronized boolean penWritable(boolean pen) {
        return foreground && pen && !controls;
    }

    synchronized long revision() { return revision; }

    synchronized boolean isCurrent(long ticket) {
        return foreground && revision == ticket;
    }

    interface Recovery {
        boolean available();
        boolean busy();
        long stylusVersion();
        boolean hasDocument();
        void postUi(Runnable action, long delayMillis);
        void postEngine(Runnable action);
        void rebuildCurrentPage();
    }

    /** Called only after the current measured chrome has been attached. */
    void repaintWhenIdle(long ticket, Recovery recovery) {
        if (!isCurrent(ticket) || !recovery.available()) return;
        if (recovery.busy()) {
            recovery.postUi(() -> repaintWhenIdle(ticket, recovery), 100);
            return;
        }
        long input = recovery.stylusVersion();
        recovery.postEngine(() -> {
            if (!isCurrent(ticket) || !recovery.hasDocument()) return;
            if (input != recovery.stylusVersion()) {
                recovery.postUi(() -> repaintWhenIdle(ticket, recovery), 0);
                return;
            }
            recovery.rebuildCurrentPage();
        });
    }
}
