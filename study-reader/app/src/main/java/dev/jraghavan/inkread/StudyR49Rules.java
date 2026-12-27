/* SPDX-License-Identifier: AGPL-3.0-only */
package dev.jraghavan.inkread;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** Preserve only unambiguous exact authored choices through an editor reorder. */
final class StudyR49Rules {
    private StudyR49Rules() {}

    static Set<Integer> retainedChoices(List<String> before, Set<Integer> selected, List<String> after) {
        Set<Integer> result = new LinkedHashSet<>();
        for (int index : selected) {
            if (index < 0 || index >= before.size()) throw new IllegalArgumentException("Invalid old selection");
            String label = before.get(index);
            int target = after.indexOf(label);
            if (target >= 0 && target == after.lastIndexOf(label)) result.add(target);
        }
        return result;
    }
}
