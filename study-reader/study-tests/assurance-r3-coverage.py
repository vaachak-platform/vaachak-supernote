#!/usr/bin/env python3
"""R3 exact R2 floors and new changed-line coverage, with all prior gates retained."""
import importlib.util
import json
from pathlib import Path
import sys

def load(name):
    spec = importlib.util.spec_from_file_location(name, Path(__file__).with_name(name + '.py'))
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    return module

R2_HEAD = load('assurance-r3-lines').R2_HEAD
r2 = load('assurance-r2-coverage')

def floors(report):
    r2.jvm_floors(report)
    row = report['whole_reader']
    c, m = row['covered'], row['missed']
    if c < 2909 or c * 8550 < 2909 * (c + m):
        raise ValueError('R3 whole-reader coverage below exact R2 baseline')
    return report

def main(xml, output):
    prior = r2.jvm(xml)
    floors(prior['jvm'])
    patch = r2.changed_floors(r2.load('closure-metrics').patch(xml, r2.diff(R2_HEAD), R2_HEAD))
    report = {'baseline': R2_HEAD, 'r3_changed': patch, 'cumulative_r2': prior,
              'status': 'JVM-only; actual Android interaction qualification is separately required'}
    output.write_text(json.dumps(report,indent=2) + '\n')
    print('PASS: R3 exact R2 JVM non-regression and changed-line gate')

if __name__ == '__main__':
    main(*map(Path,sys.argv[1:]))
