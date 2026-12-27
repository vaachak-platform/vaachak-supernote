#!/usr/bin/env python3
"""Independent hosted R4.4.2 mapped executable JVM gate; not physical qualification."""
import hashlib
import importlib.util
import json
from pathlib import Path
import sys

HERE = Path(__file__).resolve().parent
ROOT = HERE.parent.parent

def load(name):
    spec = importlib.util.spec_from_file_location(name, HERE / (name + '.py'))
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    return module

def qualify(xml, output):
    source = json.loads((HERE / 'assurance-r442-source.json').read_text())
    scope = HERE / 'assurance-r442-main.diff'
    if hashlib.sha256(scope.read_bytes()).hexdigest() != source['diff_sha256']:
        raise ValueError('R4.4.2 scope checksum mismatch')
    expected = {line[6:] for line in scope.read_text().splitlines() if line.startswith('+++ b/')}
    if not expected or set(source['source']) != expected:
        raise ValueError('R4.4.2 source inventory mismatch')
    for path in expected:
        if hashlib.sha256((ROOT / path).read_bytes()).hexdigest() != source['source'][path]:
            raise ValueError('R4.4.2 source postimage mismatch: ' + path)
    metrics = load('closure-metrics')
    report = metrics.patch(xml, scope.read_text(), 'exact staged R4.4.1 manifest')
    output.write_text(json.dumps(report, indent=2) + '\n')
    if not report['files'] or not all(row['source_matched'] for row in report['files']):
        raise ValueError('R4.4.2 source coverage mapping missing')
    load('assurance-r2-coverage').changed_floors(report)
    print('PASS: R4.4.2 exact source mapped JVM changed-line coverage')

if __name__ == '__main__':
    qualify(*map(Path, sys.argv[1:]))
