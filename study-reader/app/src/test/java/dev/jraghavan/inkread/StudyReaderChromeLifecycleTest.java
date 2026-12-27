/* SPDX-License-Identifier: AGPL-3.0-only */
package dev.jraghavan.inkread;
import org.junit.Test;
public final class StudyReaderChromeLifecycleTest {
    @Test public void initialAndModal() { StudyReaderChromeLifecycleChecks.initialAndModal(); }
    @Test public void actualFocusCycle() { StudyReaderChromeLifecycleChecks.actualFocusCycle(); }
    @Test public void pauseAndDismiss() { StudyReaderChromeLifecycleChecks.pauseAndDismiss(); }
    @Test public void actualRecoveryScheduling() { StudyReaderChromeLifecycleChecks.actualRecoveryScheduling(); }
    @Test public void rapidTransitions() { StudyReaderChromeLifecycleChecks.rapidTransitions(); }
}
