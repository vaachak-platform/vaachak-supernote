#!/usr/bin/env python3
"""D07-R2-FINAL: enforce removal across the entire lockfile, not just host features."""
import sys
import tomllib
from pathlib import Path

RETIRED = {'bincode', 'chrono', 'ttf-parser', 'hyphenation', 'hyphenation_commons', 'owned_ttf_parser', 'ab_glyph'}
REQUIRED = {'hypher': '0.1.8', 'skrifa': '0.39.0', 'feed-rs': '3.1.0', 'pdfium-render': '0.9.7', 'latex-rust': '3.0.3', 'zip': '9.5.1', 'rbook': '0.7.13', 'rusqlite': '0.41.0', 'serde_json': '1.0.157'}


def verify(path):
    packages = tomllib.loads(Path(path).read_text())['package']
    retired = sorted(f"{p['name']} {p['version']}" for p in packages if p['name'] in RETIRED)
    if retired:
        raise ValueError('Retired dependencies remain: ' + ', '.join(retired))
    for name, version in REQUIRED.items():
        actual = {p['version'] for p in packages if p['name'] == name}
        if actual != {version}:
            raise ValueError(f'{name}: expected only {version}, got {sorted(actual)}')
    print('PASS: exact maintained replacement versions; retired packages absent from entire lockfile')


if __name__ == '__main__':
    verify(sys.argv[1])
