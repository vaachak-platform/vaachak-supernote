/* SPDX-License-Identifier: AGPL-3.0-only */
package dev.jraghavan.inkread;

import java.util.ArrayList;
import java.util.List;

/** Test-only witness for a real platform-injected gesture, observed at the actual
 * Activity Window.Callback. Records must be made on delivery, never by the injector. */
public final class StudyQaDispatchEvidence {
    private final long downTime;
    private final float x, y;
    private final int terminal, source, fingerTool;
    private final List<String> events = new ArrayList<>();
    private int matched;
    private boolean invalid;

    public StudyQaDispatchEvidence(long downTime, float x, float y, int terminal, int source, int fingerTool) {
        if (terminal != 1 && terminal != 3) throw new IllegalArgumentException("Expected UP or CANCEL");
        this.downTime = downTime;
        this.x = x;
        this.y = y;
        this.terminal = terminal;
        this.source = source;
        this.fingerTool = fingerTool;
    }

    public synchronized void observed(long down, long time, int action, int observedSource, int tool,
                                      int count, float rawX, float rawY, boolean consumed) {
        events.add("action=" + action + ",source=" + observedSource + ",tool=" + tool +
                ",count=" + count + ",down=" + down + ",time=" + time + ",x=" + rawX +
                ",y=" + rawY + ",consumed=" + consumed);
        if (down != downTime || time < downTime || observedSource != source ||
                tool != fingerTool || count != 1 || !Float.isFinite(rawX) || !Float.isFinite(rawY) ||
                Math.abs(rawX-x)>2f || Math.abs(rawY-y)>2f || !consumed ||
                matched >= 2 || action != (matched == 0 ? 0 : terminal)) {
            invalid = true;
            return;
        }
        matched++;
    }

    public synchronized boolean accepted() { return !invalid && matched == 2 && events.size() == 2; }
    public synchronized boolean complete() { return invalid || matched >= 2; }
    public synchronized String summary() { return "matched=" + matched + ",invalid=" + invalid + ",events=" + events; }
}
