/* SPDX-License-Identifier: AGPL-3.0-only */
package dev.jraghavan.inkread;

import org.junit.Test;

public class StudyFilesR2Test {
    @Test public void linkedDirectory() throws Exception { StudyFilesR2Checks.linkedDirectory(); }
    @Test public void existingEditionAndInk() throws Exception { StudyFilesR2Checks.existingEditionAndInk(); }
    @Test public void linkedEdition() throws Exception { StudyFilesR2Checks.linkedEdition(); }
    @Test public void oversizedExistingEdition() throws Exception { StudyFilesR2Checks.oversizedExistingEdition(); }
    @Test public void notebookAndRegularDirectory() throws Exception { StudyFilesR2Checks.notebookAndRegularDirectory(); }
}
