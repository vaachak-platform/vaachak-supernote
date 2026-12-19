#!/usr/bin/env python3
"""Require the D07 Gradle unit tests to execute; no skip/zero-test success."""
from pathlib import Path
import sys
import xml.etree.ElementTree as ET

EXPECTED = {
    'ExamEngineTest': 10, 'LearningEngineTest': 11, 'LocalLearningStoreTest': 9, 'ProtectedLearningStoreTest': 6,
    'TutorCoverageTest': 8, 'TutorCoverageValidationTest': 3, 'TutorEngineTest': 15,
    'TutorPlanningTest': 9, 'TutorPlanContractTest': 4, 'PracticeDraftTest': 5,
    'dev.jraghavan.inkread.StudyNotebookStoreTest': 6, 'dev.jraghavan.inkread.WorkspaceRecoveryTest': 8,
    'dev.jraghavan.inkread.StudyReaderSelectionTest': 10,
    'dev.jraghavan.inkread.StudyInkInventoryTest': 2,
    'dev.jraghavan.inkread.StudyPageExcerptTest': 6,
    'dev.jraghavan.inkread.StudyAssuranceTest': 5,
    'dev.jraghavan.inkread.StudyContinuousPdfTest': 4,
    'dev.jraghavan.inkread.StudyFilesR2Test': 5,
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
    total += count
    print(f'PASS: {name}: {count} tests')
print(f'PASS: {total} D07 learning and notebook unit tests executed without failure or skip')
