#!/usr/bin/env python3
"""Retain the accepted PR47 measured line floors in addition to original D07 gates."""
import importlib.util
import json
from pathlib import Path
import sys


def check(report):
    reader = report['whole_reader']
    vault = report['packages']['org/vaachak/study/core/vault']
    if not (reader['covered'] >= 2860 and vault['covered'] >= 1777 and
            vault['covered'] * 1854 >= 1777 * (vault['covered'] + vault['missed'])):
        raise ValueError('Reader/vault measured PR47 baseline regression')
    return report


if __name__ == '__main__':
    spec = importlib.util.spec_from_file_location('qualification', Path(__file__).with_name('qualify-reader.py'))
    q = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(q)
    report = check(q.coverage(Path(sys.argv[1])))
    Path(sys.argv[2]).write_text(json.dumps({'scope': 'PR47 measured non-regression; original D07 floors retained',
        'baseline': 'a10a27a7a84e1c0cb5dcc1571d1aa0e8e1403c5b', 'coverage': report}, indent=2) + '\n')
    print('PASS: accepted PR47 measured reader/vault coverage floors')
