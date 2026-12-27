/* SPDX-License-Identifier: AGPL-3.0-only */
package dev.jraghavan.inkread;

import org.junit.Test;

public class StudyR31Test {
    @Test public void epubRoundTrip() { StudyR31Checks.epubRoundTrip(); }
    @Test public void epubPreconditions() { StudyR31Checks.epubPreconditions(); }
    @Test public void epubNativeMismatch() { StudyR31Checks.epubNativeMismatch(); }
    @Test public void pdfAdjacentRestore() { StudyR31Checks.pdfAdjacentRestore(); }
    @Test public void pdfInitialRefusal() { StudyR31Checks.pdfInitialRefusal(); }
    @Test public void pdfLaterRefusal() { StudyR31Checks.pdfLaterRefusal(); }
    @Test public void asynchronousAcceptance() { StudyR31Checks.asynchronousAcceptance(); }
    @Test public void asynchronousStaleness() { StudyR31Checks.asynchronousStaleness(); }
    @Test public void singleRange() { StudyR31Checks.singleRange(); }
}
