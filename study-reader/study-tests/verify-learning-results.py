#!/usr/bin/env python3
"""Require the D07 Gradle unit tests to execute; no skip/zero-test success."""
from pathlib import Path
import sys
import re
import xml.etree.ElementTree as ET

EXPECTED = {
    'ExamEngineTest': 10, 'LearningEngineTest': 11, 'LocalLearningStoreTest': 9, 'ProtectedLearningStoreTest': 7,
    'TutorCoverageTest': 8, 'TutorCoverageValidationTest': 3, 'TutorEngineTest': 15,
    'TutorPlanningTest': 9, 'TutorPlanContractTest': 4, 'PracticeDraftTest': 5,
    'dev.jraghavan.inkread.StudyNotebookStoreTest': 6, 'dev.jraghavan.inkread.WorkspaceRecoveryTest': 8,
    'dev.jraghavan.inkread.StudyReaderSelectionTest': 10,
    'dev.jraghavan.inkread.StudyInkInventoryTest': 2,
    'dev.jraghavan.inkread.StudyPageExcerptTest': 6,
    'dev.jraghavan.inkread.StudyAssuranceTest': 5,
    'dev.jraghavan.inkread.StudyContinuousPdfTest': 4,
    'dev.jraghavan.inkread.StudyFilesR2Test': 5,
    'dev.jraghavan.inkread.StudyR3Test': 7,
    'dev.jraghavan.inkread.StudyContinuousEpubTest': 4,
    'dev.jraghavan.inkread.StudyR31Test': 9,
    'dev.jraghavan.inkread.StudyR32Test': 8,
    'dev.jraghavan.inkread.StudyR4PresentationTest': 6,
    'dev.jraghavan.inkread.StudyR4HostUiTest': 19,
    'dev.jraghavan.inkread.StudyR411LayoutTest': 1,
    'dev.jraghavan.inkread.StudyR412PresentationTest': 1,
    'dev.jraghavan.inkread.StudyR410Test': 1,
    'dev.jraghavan.inkread.StudyR49Test': 2,
    'dev.jraghavan.inkread.StudyR46LayoutTest': 2,
    'dev.jraghavan.inkread.StudyR44ChromeHostTest': 4,
    'dev.jraghavan.inkread.StudyPaletteLifecycleTest': 5,
    'dev.jraghavan.inkread.StudyReaderChromeLifecycleTest': 5,
    'dev.jraghavan.inkread.StudyR481ReaderLifecycleHostTest': 1,
    'dev.jraghavan.inkread.StudyR482SaveHostTest': 1,
}
root = Path(sys.argv[1])
total = 0
for name, minimum in EXPECTED.items():
    qualified = name if '.' in name else 'org.vaachak.study.core.vault.' + name
    path = root / ('TEST-' + qualified + '.xml')
    report = ET.parse(path).getroot()
    count = int(report.attrib['tests'])
    assert count >= minimum, (name, count, minimum)
    assert all(int(report.get(key, '0')) == 0 for key in ('errors', 'failures', 'skipped')), name
    assert len(report.findall('testcase')) == count, name
    if name.endswith('.StudyR4HostUiTest'):
        required = {'r44DialogGeometryPresetsAndCancel', 'backupPassphraseFieldsMeetMinimumAndCancelSafely', 'collectionCreateDuplicateRenameMembershipAndFilter', 'plannerPreviewOrderPersistAndTodaySummary', 'examPenaltyNavigatorSaveResumeAndFrozenScore', 'tutorPreferencesEvidenceDiagnosticAndSavedLesson', 'wideCatalogSearchPaginationMetadataAndSourceLaunch', 'practiceInvalidCountSavedSessionAndImmutableResults', 'linkedPublicationDetailsAndSourceNavigation', 'narrowCatalogAndNotebookLinkAndImmutableRename', 'emptyWorkspaceNavigationAndSettingsPersistence', 'importPreviewCancelThenConfirmCardsAndQuestions', 'populatedTodayAndFlashcardReviewPersisted', 'r46AdaptiveDashboardAndCoverFallback', 'r46NarrowSettingsAndDashboardRetainActions', 'r49ExactRelinkAndNoReplacementOfOriginal', 'r49EditedQuestionAndRevisedCardRequireExplicitReview','r410SelectionRoutesAndSettings','r411TextNotesAndHighlightRegister'}
        executed = [re.sub(r'\[27\]$', '', case.attrib['name']) for case in report.findall('testcase')]
        assert len(executed) == len(required) and set(executed) == required, (name, executed)
    if name.endswith('.StudyR412PresentationTest'):
        assert count == 1 and {case.attrib['name'] for case in report.findall('testcase')} == {'presentationRules'}
    if name.endswith('.StudyR411LayoutTest'):
        assert count == 1 and {case.attrib['name'] for case in report.findall('testcase')} == {'selectionGeometry'}
    if name.endswith('.StudyR410Test'):
        assert count == 1 and {case.attrib['name'] for case in report.findall('testcase')} == {'selectionRoutes'}
    if name.endswith('.StudyR49Test'):
        assert count == 2 and {case.attrib['name'] for case in report.findall('testcase')} == {'exactRestore','retainedAnswerIdentity'}
    if name.endswith('.StudyR46LayoutTest'):
        assert count == 2 and {case.attrib['name'] for case in report.findall('testcase')} == {'adaptiveGeometry','visibleTitles'}
    if name.endswith('.StudyR44ChromeHostTest'):
        required = {'paletteTouchCancelAccessibilityAndActions', 'readerMenuWrapsAndRoutesSaveThroughBack', 'readerSelectionDefaultScaleUsesActualChoiceDialog', 'paletteReattachAfterTraversalRetainsActualVisibleBounds'}
        executed = [re.sub(r'\[27\]$', '', case.attrib['name']) for case in report.findall('testcase')]
        assert len(executed) == len(required) and set(executed) == required, (name, executed)
    if name.endswith('.StudyPaletteLifecycleTest'):
        required = {'traversalAndFreshGeometry', 'invalidationRetries', 'newerRequestWins', 'detachedRequestIgnored', 'repeatedTransitions'}
        assert count == len(required) and {case.attrib['name'] for case in report.findall('testcase')} == required, name
    if name.endswith('.StudyReaderChromeLifecycleTest'):
        assert count == 5 and {case.attrib['name'] for case in report.findall('testcase')} == {'initialAndModal','actualFocusCycle','pauseAndDismiss','rapidTransitions','actualRecoveryScheduling'}, name
    if name.endswith('.StudyR481ReaderLifecycleHostTest'):
        assert count == 1 and {re.sub(r'\[27\]$', '', case.attrib['name']) for case in report.findall('testcase')} == {'actualReaderControlsFocusResumeAndRecovery'}, name
    if name.endswith('.StudyR482SaveHostTest'):
        assert count == 1 and {re.sub(r'\[27\]$', '', case.attrib['name']) for case in report.findall('testcase')} == {'explicitSaveIsDistinctFromBackAndRetainsFailedInk'}, name
    total += count
    print(f'PASS: {name}: {count} tests')
print(f'PASS: {total} D07 learning and notebook unit tests executed without failure or skip')

# R2 hosted suites had 445 tests with zero failures/errors/skips; R3 adds 11; R3.1 adds nine; R3.2 adds eight.
all_count = 0
for path in sorted(root.glob('TEST-*.xml')):
    suite = ET.parse(path).getroot()
    tests = int(suite.attrib['tests'])
    assert all(int(suite.get(key, '0')) == 0 for key in ('errors', 'failures', 'skipped')), path.name
    assert len(suite.findall('testcase')) == tests, path.name
    all_count += tests
assert all_count >= 522, f'All-suite JVM regression count below R4.12 floor: {all_count}'
print(f'PASS: {all_count} total JVM tests executed without failure or skip')
