/* SPDX-License-Identifier: AGPL-3.0-only */
package dev.jraghavan.inkread;
import org.junit.Test;
public class StudyR49Test {
    @Test public void exactRestore() throws Exception { StudyR49Checks.exactRestore(); }
    @Test public void retainedAnswerIdentity() { StudyR49Checks.retainedAnswerIdentity(); }
}
