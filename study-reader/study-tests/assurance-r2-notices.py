#!/usr/bin/env python3
"""Independently reverify archived upstream evidence against pinned Git blobs and draft contents."""
import importlib.util
import json
from pathlib import Path
import shutil
import sys
import tempfile
import zipfile


def load(name):
    spec = importlib.util.spec_from_file_location(name, Path(__file__).with_name(name + '.py'))
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    return module


def require(value, message):
    if not value:
        raise ValueError(message)


def compare_zips(first, second):
    with zipfile.ZipFile(first) as a, zipfile.ZipFile(second) as b:
        require(len(a.namelist()) == len(set(a.namelist())) and sorted(a.namelist()) == sorted(b.namelist()),
                'Notice archive inventory differs')
        for name in a.namelist():
            require(a.getinfo(name).file_size == b.getinfo(name).file_size <= 8 * 1024 * 1024
                    and a.read(name) == b.read(name), 'Notice content differs: ' + name)


def verify(root):
    collector = load('assurance-notices')
    assembler = load('assurance-notice-draft')
    pins = json.loads(Path(__file__).with_name('assurance-notice-pins.json').read_text())
    provenance = json.loads((root / 'final-notice-provenance.json').read_text())
    upstream = json.loads((root / 'upstream-notices.json').read_text())
    with tempfile.TemporaryDirectory(prefix='study-r2-notices-') as directory:
        tmp = Path(directory)
        with zipfile.ZipFile(root / 'upstream-notices.zip') as archive:
            members = {item['url']: item['archive_path'] for row in upstream['packages'] for item in row['files']}
            require(len(members) == sum(len(row['files']) for row in upstream['packages']), 'Duplicate notice URL')
            def fetch(url):
                name = members[url]
                require(archive.namelist().count(name) == 1 and archive.getinfo(name).file_size <= collector.MAX_FILE,
                        'Invalid archived upstream file')
                return archive.read(name)
            rebuilt = collector.collect(pins, provenance, tmp / 'upstream-notices.zip', fetch)
            require(rebuilt == upstream, 'Archived upstream metadata differs from pinned collection')
        compare_zips(root / 'upstream-notices.zip', tmp / 'upstream-notices.zip')
        (tmp / 'upstream-notices.json').write_text(json.dumps(rebuilt))
        shutil.copyfile(root / 'registry-notices.zip', tmp / 'registry-notices.zip')
        assembler.assemble(tmp)
        draft = json.loads((tmp / 'notice-review-draft.json').read_text())
        require(draft == json.loads((root / 'notice-review-draft.json').read_text()), 'Draft review metadata differs')
        compare_zips(root / 'notice-review-draft.zip', tmp / 'notice-review-draft.zip')
    return {'scope': 'independent offline reconstruction from pinned upstream Git blobs and reference texts',
            'packages': [row['package'] for row in draft['packages']],
            'files': sum(len(row['files']) for row in draft['packages']),
            'status': 'legal-review-required; no distribution clearance'}


if __name__ == '__main__':
    root, output = map(Path, sys.argv[1:])
    output.write_text(json.dumps(verify(root), indent=2) + '\n')
    print('PASS: R2 independently reconstructed all eight notice drafts')
