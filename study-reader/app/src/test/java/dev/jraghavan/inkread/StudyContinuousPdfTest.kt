/* SPDX-License-Identifier: AGPL-3.0-only */
package dev.jraghavan.inkread

import org.junit.Test

class StudyContinuousPdfTest {
    @Test fun exactEdges() = StudyContinuousPdfChecks.exactEdges()
    @Test fun rejectGapsAndWrongEdges() = StudyContinuousPdfChecks.rejectGapsAndWrongEdges()
    @Test fun rejectForeignViewport() = StudyContinuousPdfChecks.rejectForeignViewport()
    @Test fun boundedAndTransactional() = StudyContinuousPdfChecks.boundedAndTransactional()
}
