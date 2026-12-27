/* SPDX-License-Identifier: AGPL-3.0-only */
package dev.jraghavan.inkread;

import org.junit.Test;

public class StudyR32Test {
    @Test public void epubMenu() { StudyR32Checks.epubMenu(); }
    @Test public void pdfMenu() { StudyR32Checks.pdfMenu(); }
    @Test public void unofferedMenuActions() { StudyR32Checks.unofferedMenuActions(); }
    @Test public void pdfMultiAndSingle() { StudyR32Checks.pdfMultiAndSingle(); }
    @Test public void pdfPageRefusals() { StudyR32Checks.pdfPageRefusals(); }
    @Test public void epubNativeRouting() { StudyR32Checks.epubNativeRouting(); }
    @Test public void wrongFormatOrAbsent() { StudyR32Checks.wrongFormatOrAbsent(); }
    @Test public void rejectedRestoration() { StudyR32Checks.rejectedRestoration(); }
}
