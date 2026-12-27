#!/usr/bin/env python3
"""R2 non-regression and changed-line gates. No coverage filtering or rounded comparisons."""
import argparse
import importlib.util
import json
from pathlib import Path
import subprocess

BASE = '1ff6c02205e739a3bd9f956427cbb2b267fa7047'
R1_BASE = 'a10a27a7a84e1c0cb5dcc1571d1aa0e8e1403c5b'
R1_UI = {
    'LassoController.kt': [431, 432, 433, 434, 435, 448, 449, 450],
    'ReaderActivity.kt': [286, 288, 289, 851, 854, 855, 856, 857, 860, 861, 862, 863, 864,
                          865, 867, 868, 869, 870, 871, 872, 873, 874, 875, 876, 925],
    'StudyHomeActivity.kt': list(range(293, 304)),
}


def load(name):
    spec = importlib.util.spec_from_file_location(name, Path(__file__).with_name(name + '.py'))
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    return module


def require(ok, message):
    if not ok:
        raise ValueError(message)


def jvm_floors(report):
    # The original D06 and PR47 checks run independently before these exact R1 floors.
    reader = report['whole_reader']
    vault = report['packages']['org/vaachak/study/core/vault']
    for name, value, covered, lines in [('reader', reader, 2891, 8543), ('vault', vault, 1777, 1854)]:
        c, m = value['covered'], value['missed']
        require(type(c) is int and type(m) is int and c >= covered and m >= 0
                and c * lines >= covered * (c + m), f'R2 {name} coverage regression')
    return report


def native_floors(report):
    c, n = report['covered'], report['lines']
    require(type(c) is int and type(n) is int and 26179 <= c <= n and c * 27699 >= 26179 * n,
            'R2 comparable native coverage regression')
    files = report['files']
    require(bool(files) and all(type(row['covered']) is int and type(row['count']) is int
            and 0 <= row['covered'] <= row['count'] for row in files.values()), 'Invalid native per-file totals')
    require(sum(row['covered'] for row in files.values()) == c
            and sum(row['count'] for row in files.values()) == n, 'Native per-file sum mismatch')
    return report


def changed_floors(report):
    files = report['files']
    c, m = report['covered'], report['missed']
    require(bool(files) and all(row['source_matched'] for row in files), 'Changed source absent from coverage mapping')
    require(sum(len(row['covered']) for row in files) == c
            and sum(len(row['missed']) for row in files) == m, 'Changed coverage sum mismatch')
    require(c + m > 0 and 5 * c >= 4 * (c + m), 'R2 mapped executable changed-line coverage below 80%')
    return report


def diff(base):
    subprocess.run(['git', 'merge-base', '--is-ancestor', base, 'HEAD'], check=True)
    return subprocess.check_output(['git', 'diff', '--no-renames', '--unified=0', base, 'HEAD',
                                    '--', 'app/src/main'], text=True)


def jvm(xml):
    floors = jvm_floors(load('qualify-reader').coverage(xml))
    metrics = load('closure-metrics')
    patch = changed_floors(metrics.patch(xml, diff(BASE), BASE))
    # Preserve the original 44-line ledger. Track unchanged source lines through
    # exact R2-to-HEAD hunks; edited/deleted lines stay unresolved, never covered.
    ui = {}
    r1 = metrics.patch(xml, diff(R1_BASE), R1_BASE)
    by_name = {Path(row['path']).name: row for row in r1['files']}
    for name, lines in R1_UI.items():
        row = by_name[name]
        covered, missed = set(row['covered']), set(row['missed'])
        current = load('assurance-r3-lines').current_lines(name, lines)
        unresolved = [old for old, new in current.items() if new is None]
        require(all(new in (covered | missed) for new in current.values() if new is not None),
                'Unchanged R1 UI coverage line identity unavailable: ' + name)
        exercised = [old for old,new in current.items() if new in covered]
        ui[name] = {'covered_by_jvm': exercised, 'still_missed': [old for old in lines if old not in exercised],
                    'current_line_map': current, 'replaced_or_deleted_unqualified': unresolved}
    return {'baseline': BASE, 'jvm': floors, 'r2_changed': patch, 'r1_ui': ui,
            'r1_ui_status': 'device integration evidence separately required; JVM-only report'}


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument('mode', choices=['jvm', 'native'])
    parser.add_argument('source', type=Path)
    parser.add_argument('output', type=Path)
    args = parser.parse_args()
    if args.mode == 'jvm':
        report = jvm(args.source)
    else:
        report = {'baseline': BASE, 'native': native_floors(json.loads(args.source.read_text()))}
    args.output.write_text(json.dumps(report, indent=2) + '\n')
    print('PASS: R2 ' + args.mode + ' strengthened automated coverage gate')


if __name__ == '__main__':
    main()
