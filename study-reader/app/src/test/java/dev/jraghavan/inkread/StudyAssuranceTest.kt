/* SPDX-License-Identifier: AGPL-3.0-only */
package dev.jraghavan.inkread

import org.junit.Test

class StudyAssuranceTest {
    @Test fun sourceNavigation() = StudyAssuranceChecks.sourceNavigation()
    @Test fun refuseSnapshotLinks() = StudyAssuranceChecks.refuseSnapshotLinks()
    @Test fun refusePublishLinks() = StudyAssuranceChecks.refusePublishLinks()
    @Test fun directoryPublicationBoundaries() = StudyAssuranceChecks.directoryPublicationBoundaries()
    @Test fun authenticatedBoundaries() = StudyAssuranceChecks.authenticatedBoundaries()
}
