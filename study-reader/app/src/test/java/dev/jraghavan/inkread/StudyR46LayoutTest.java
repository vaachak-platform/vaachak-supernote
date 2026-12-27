/* SPDX-License-Identifier: AGPL-3.0-only */
package dev.jraghavan.inkread;
import org.junit.Test;
public class StudyR46LayoutTest {
    @Test public void adaptiveGeometry() { StudyR46LayoutChecks.adaptive(); }
    @Test public void visibleTitles() { StudyR46LayoutChecks.titles(); }
}
