/* SPDX-License-Identifier: AGPL-3.0-only */
package dev.jraghavan.inkread

import org.junit.Test

class StudyPageExcerptTest {
    @Test fun roundTrip() = StudyPageExcerptChecks.roundTrip()
    @Test fun malformed() = StudyPageExcerptChecks.malformed()
    @Test fun draftLifecycle() = StudyPageExcerptChecks.draftLifecycle()
    @Test fun epubRoundTrip() = StudyPageExcerptChecks.epubRoundTrip()
    @Test fun persistence() = StudyPageExcerptChecks.persistence()
    @Test fun renderBuffer() = StudyPageExcerptChecks.renderBuffer()
}
