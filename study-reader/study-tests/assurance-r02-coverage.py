"""Check actual production changes from the sanitized Study R01 commit."""
import importlib.util
import json
from pathlib import Path
import sys

BASE = '332c9a9e38020e9ff1cc19b70a858a571ebd48c8'
SPEC = importlib.util.spec_from_file_location('r2', Path(__file__).with_name('assurance-r2-coverage.py'))
r2 = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(r2)


def qualify(xml, output):
    report = r2.load('closure-metrics').patch(xml, r2.diff(BASE), BASE)
    output.write_text(json.dumps(report, indent=2) + '\n')
    r2.changed_floors(report)
    mapped = {Path(f['path']).name for f in report['files'] if f['covered'] or f['missed']}
    r2.require({'ReaderActivity.kt', 'ToolPalette.kt', 'StudyHomeActivity.kt'} <= mapped,
               'Missing R02 production coverage')
    print('PASS R02 mapped executable lines', report['covered'], 'covered,', report['missed'], 'missed')


if __name__ == '__main__':
    qualify(*map(Path, sys.argv[1:]))
