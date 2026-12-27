/* SPDX-License-Identifier: AGPL-3.0-only */
package dev.jraghavan.inkread;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** QA only. Compare native page-space coordinates in memory. Never export paths. */
public final class StudyEraseEvidence {
    private StudyEraseEvidence() {}
    private static void need(boolean ok) {
        if (!ok) throw new IllegalStateException("Unexpected native erase geometry");
    }
    private static float[][] ordered(float[][] input) {
        float[][] copy = input.clone();
        for (float[] row : copy) {
            need(row.length >= 4 && row.length % 2 == 0);
            for (float value : row) need(Float.isFinite(value));
        }
        Arrays.sort(copy, (a,b) -> Float.compare(a[1],b[1]));
        return copy;
    }
    private static void take(List<float[]> paths, float[] expected) {
        for (int i = 0; i < paths.size(); i++) {
            if (Arrays.equals(expected, paths.get(i))) {
                paths.remove(i);
                return;
            }
        }
        throw new IllegalStateException("Untouched ink changed");
    }
    public static void verify(float[][] original, float[][] after, boolean precision) {
        float[][] lines = ordered(original);
        need(lines.length == (precision ? 3 : 4) && after.length == (precision ? 4 : 3));
        List<float[]> left = new ArrayList<>(Arrays.asList(ordered(after)));
        if (!precision) {
            for (int i = 1; i < lines.length; i++) take(left, lines[i]);
            return;
        }
        take(left, lines[0]);
        take(left, lines[2]);
        left.sort((a,b) -> Float.compare(a[0],b[0]));
        float[] a = left.get(0), b = left.get(1), mid = lines[1];
        float start = mid[0], end = mid[mid.length-2], length = end-start;
        need(length > 0 && start == a[0] && mid[1] == a[1]);
        need(end == b[b.length-2] && mid[mid.length-1] == b[b.length-1]);
        need(a[a.length-2] < b[0] && a[a.length-2]-start >= length*0.2f &&
             end-b[0] >= length*0.2f);
        need(a[a.length-2] < start+length*0.6f && b[0] > start+length*0.4f);
    }
}
