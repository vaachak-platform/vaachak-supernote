/* SPDX-License-Identifier: AGPL-3.0-only */
package dev.jraghavan.inkread;

import org.junit.Test;

public class StudyR4PresentationTest {
    @Test public void navigationAndParents() { StudyR4PresentationChecks.routes(); }
    @Test public void allTypographyPresets() { StudyR4PresentationChecks.typography(); }
    @Test public void authorSearchFormatCollectionAndOrdering() { StudyR4PresentationChecks.catalog(); }
    @Test public void validCollectionLabels() { StudyR4PresentationChecks.collectionNames(); }
    @Test public void exactCountsAndExamStatus() { StudyR4PresentationChecks.countsAndStatus(); }
    @Test public void schedulingIntervalLabels() { StudyR4PresentationChecks.intervals(); }
}
