#!/usr/bin/env python3
"""Measure fixture timings and changed JVM source lines without inventing coverage."""
import json
import re
import statistics
import subprocess
import sys
import xml.etree.ElementTree as ET
from pathlib import Path

BASE = '095f3453dff4c7922b4ffd0cfe185b465d38d418'
FINAL_BASE = '7293084210ee1cbe670c113d049adda3873b9d67'
ASSURANCE_BASE = '5f4a9e7a0ba5e65101da211885a3d281e9a7b649'
ASSURANCE_R1_BASE = 'a10a27a7a84e1c0cb5dcc1571d1aa0e8e1403c5b'
FIXTURES = {'epub-sample', 'epub-styled', 'epub-illustrated', 'pdf-minimal', 'pdf-links', 'pdf-outline'}


def corpus(text):
    rows = {}
    for name, sample, *values in re.findall(r'CLOSURE_BENCH ([\w-]+) (\d+) (\d+) (\d+) (\d+)', text):
        sample = int(sample)
        if name not in FIXTURES or sample not in range(3) or (name, sample) in rows:
            raise ValueError('Unexpected or duplicate fixture measurement')
        rows[name, sample] = list(map(int, values))
    if set(rows) != {(name, i) for name in FIXTURES for i in range(3)}:
        raise ValueError('Missing fixture measurements')
    return {'scope': 'host synthetic fixture measurements; not device performance', 'samples': 18,
            'fixtures': {name: {metric: {'median_us': statistics.median(rows[name, i][j] for i in range(3)),
                                         'max_us': max(rows[name, i][j] for i in range(3))}
                                for j, metric in enumerate(('open', 'first_render', 'repeat_render'))}
                         for name in sorted(FIXTURES)}}


def patch(xml, diff, baseline=BASE):
    coverage = {}
    for pkg in ET.parse(xml).getroot().findall('package'):
        for source in pkg.findall('sourcefile'):
            key = pkg.attrib['name'] + '/' + source.attrib['name']
            if key in coverage:
                raise ValueError('Ambiguous coverage source: ' + key)
            coverage[key] = {int(line.attrib['nr']): int(line.attrib['ci']) > 0 for line in source.findall('line')
                             if int(line.attrib['ci']) + int(line.attrib['mi']) > 0}
    if not coverage:
        raise ValueError('No coverage source mappings')
    changed = {}
    path = None
    for line in diff.splitlines():
        if line.startswith('+++ '):
            path = line[6:] if line.startswith('+++ b/') else None
        if path and path.endswith(('.kt', '.java')) and '/src/main/' in path:
            m = re.match(r'@@ -\d+(?:,\d+)? \+(\d+)(?:,(\d+))? @@', line)
            if m:
                start, count = int(m[1]), int(m[2] if m[2] is not None else 1)
                changed.setdefault(path, set()).update(range(start, start + count))
    results = []
    for path, lines in sorted(changed.items()):
        key = re.sub(r'^.*?/src/main/(java|kotlin)/', '', path)
        mapped = coverage.get(key, {})
        results.append({'path': path, 'covered': sorted(n for n in lines if mapped.get(n) is True),
                        'missed': sorted(n for n in lines if mapped.get(n) is False),
                        'source_matched': key in coverage,
                        'unmapped_or_nonexecutable': sorted(lines - mapped.keys())})
    c = sum(len(r['covered']) for r in results)
    m = sum(len(r['missed']) for r in results)
    return {'scope': 'mapped executable JVM changed lines only; unmapped lines not claimed covered',
            'baseline': baseline, 'covered': c, 'missed': m, 'mapped_percent': 100*c/(c+m) if c+m else None,
            'files': results}


if __name__ == '__main__':
    mode, source, dest = sys.argv[1:]
    if mode == 'corpus':
        report = corpus(Path(source).read_text())
    elif mode in ('patch', 'final-patch', 'assurance-patch', 'assurance-r1-patch'):
        baseline = {'patch': BASE, 'final-patch': FINAL_BASE, 'assurance-patch': ASSURANCE_BASE, 'assurance-r1-patch': ASSURANCE_R1_BASE}[mode]
        diff = subprocess.check_output(['git', 'diff', '--unified=0', baseline, 'HEAD', '--', 'app/src/main'], text=True)
        report = patch(source, diff, baseline)
    else:
        raise ValueError('Unknown metrics mode')
    Path(dest).write_text(json.dumps(report, indent=2) + '\n')
    print(f'PASS: collected {mode} evidence')
