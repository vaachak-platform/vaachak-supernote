#!/usr/bin/env python3
"""Track original R1 UI line identities through edits; replaced lines are not coverage."""
import re
import subprocess

R2_HEAD = '4d56020dc84d9fd355b621fda60d132c8d3fe07b'


def remap(lines, diff):
    hunks = []
    for row in diff.splitlines():
        if row.startswith('@@ '):
            m = re.match(r'@@ -(\d+)(?:,(\d+))? \+(\d+)(?:,(\d+))? @@', row)
            if not m:
                raise ValueError('Unrecognized diff hunk')
            a, ac, b, bc = m.groups()
            hunks.append((int(a), int(ac) if ac is not None else 1,
                          int(b), int(bc) if bc is not None else 1))
    result = {}
    for line in lines:
        shift = 0
        mapped = line
        for old, removed, _, added in hunks:
            if removed == 0:
                if line <= old:
                    break
            elif line < old:
                break
            elif line < old + removed:
                mapped = None
                break
            shift += added - removed
        result[line] = None if mapped is None else mapped + shift
    return result


def current_lines(name, lines):
    subprocess.run(['git', 'merge-base', '--is-ancestor', R2_HEAD, 'HEAD'], check=True)
    patch = subprocess.check_output(['git', 'diff', '--no-renames', '--unified=0', R2_HEAD, 'HEAD',
                                     '--', 'app/src/main/java/dev/jraghavan/inkread/' + name], text=True)
    return remap(lines, patch)
