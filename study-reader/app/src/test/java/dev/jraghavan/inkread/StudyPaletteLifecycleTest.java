/* SPDX-License-Identifier: AGPL-3.0-only */
package dev.jraghavan.inkread;

import org.junit.Test;

public final class StudyPaletteLifecycleTest {
    @Test public void traversalAndFreshGeometry() { StudyPaletteLifecycleChecks.traversalAndFreshGeometry(); }
    @Test public void invalidationRetries() { StudyPaletteLifecycleChecks.invalidationRetries(); }
    @Test public void newerRequestWins() { StudyPaletteLifecycleChecks.newerRequestWins(); }
    @Test public void detachedRequestIgnored() { StudyPaletteLifecycleChecks.detachedRequestIgnored(); }
    @Test public void repeatedTransitions() { StudyPaletteLifecycleChecks.repeatedTransitions(); }
}
