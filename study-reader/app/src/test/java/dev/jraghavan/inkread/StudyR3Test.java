/* SPDX-License-Identifier: AGPL-3.0-only */
package dev.jraghavan.inkread;

import org.junit.Test;

public class StudyR3Test {
    @Test public void startAndFinish() throws Exception { StudyR3Checks.startAndFinish(); }
    @Test public void refusedEdges() throws Exception { StudyR3Checks.refusedEdges(); }
    @Test public void refusedMalformed() throws Exception { StudyR3Checks.refusedMalformed(); }
    @Test public void chapterAndOrdering() throws Exception { StudyR3Checks.chapterAndOrdering(); }
    @Test public void overlayLifetime() throws Exception { StudyR3Checks.overlayLifetime(); }
    @Test public void overlayBounds() throws Exception { StudyR3Checks.overlayBounds(); }
    @Test public void boundedHashStream() throws Exception { StudyR3Checks.hashStream(); }
}
