#!/usr/bin/env python3
"""Assemble review-ready license candidates. Never clear the package legal-review gate."""
import hashlib
import json
from pathlib import Path, PurePosixPath
import sys
import zipfile

EXPECTED = {
    'jni@0.22.4': 'MIT OR Apache-2.0', 'jni-macros@0.22.4': 'MIT OR Apache-2.0',
    'jni-sys-macros@0.4.1': 'MIT OR Apache-2.0', 'mlua-sys@0.11.0': 'MIT',
    'rsqlite-vfs@0.2.0': 'MIT', 'r-efi@5.3.0': 'MIT OR Apache-2.0 OR LGPL-2.1-or-later',
    'r-efi@6.0.0': 'MIT OR Apache-2.0 OR LGPL-2.1-or-later', 'selectors@0.38.0': 'MPL-2.0',
}
# These are reference texts, not evidence that the other package shipped the text.
APACHE = ('jni-sys-macros@0.4.1/LICENSE-APACHE', 'c6596eb7be8581c18be736c846fb9173b69eccf6ef94c5135893ec56bd92ba08')
MPL = ('cssparser-0.37.0/LICENSE', 'fab3dd6bdab226f1c08630b1dd917e11fcb4ec5e1e020e2c16f83a0a13863e85')


def require(ok, message):
    if not ok:
        raise ValueError(message)


def sha(data):
    return hashlib.sha256(data).hexdigest()


def verified(archive, name, digest):
    require(archive.namelist().count(name) == 1, 'Missing or duplicate evidence: ' + name)
    require(0 < archive.getinfo(name).file_size <= 8 * 1024 * 1024, 'Oversized evidence')
    data = archive.read(name)
    require(sha(data) == digest, 'Evidence digest mismatch: ' + name)
    return data


def assemble(root):
    report = json.loads((root / 'upstream-notices.json').read_text())
    packages = report['packages']
    require(len(packages) == 8 and {p['package']: p['license'] for p in packages} == EXPECTED,
            'Unexpected package/license inventory')
    output = []
    with zipfile.ZipFile(root / 'upstream-notices.zip') as upstream, zipfile.ZipFile(root / 'registry-notices.zip') as registry, \
            zipfile.ZipFile(root / 'notice-review-draft.zip', 'w', compression=zipfile.ZIP_DEFLATED) as draft:
        for row in packages:
            name = row['package']
            files = []
            for item in row['files']:
                member = item['archive_path']
                require(member.startswith(name + '/') and '..' not in PurePosixPath(member).parts and
                        not member.startswith('/') and member not in draft.namelist(), 'Unexpected evidence path')
                data = verified(upstream, member, item['sha256'])
                draft.writestr(member, data)
                files.append({'path': member, 'sha256': sha(data), 'kind': item['kind']})
            if name.startswith('r-efi@'):
                ref, digest = APACHE
                data = verified(upstream, ref, digest)
                path = name + '/REFERENCE-Apache-2.0.txt'
                require(any(f['path'].endswith('/AUTHORS') for f in files), 'Missing r-efi attribution')
                draft.writestr(path, data)
                files.append({'path': path, 'sha256': digest, 'kind': 'reference-license', 'source': ref})
                proposed = 'Apache-2.0 (one permitted alternative; review attribution and obligations)'
            elif name.startswith('selectors@'):
                ref, digest = MPL
                data = verified(registry, ref, digest)
                path = name + '/REFERENCE-MPL-2.0.txt'
                require(any(f['path'].endswith('/selectors/lib.rs') for f in files), 'Missing MPL header')
                draft.writestr(path, data)
                files.append({'path': path, 'sha256': digest, 'kind': 'reference-license', 'source': ref})
                proposed = 'MPL-2.0 (reference text; review corresponding source and Exhibit B status)'
            else:
                require(any(f['kind'] == 'license' for f in files), 'Missing upstream text')
                proposed = row['license']
            output.append({'package': name, 'source_commit': row['source_commit'], 'declared': row['license'],
                           'proposed': proposed, 'files': files, 'status': 'legal-review-required'})
    expected = {f['path']: f['sha256'] for row in output for f in row['files']}
    with zipfile.ZipFile(root / 'notice-review-draft.zip') as draft:
        require(len(expected) == len(draft.namelist()) and set(expected) == set(draft.namelist()), 'Draft inventory mismatch')
        for name, digest in expected.items():
            verified(draft, name, digest)
    result = {'status': 'review-draft-only; all eight reviews remain required', 'packages': output}
    (root / 'notice-review-draft.json').write_text(json.dumps(result, indent=2) + '\n')
    print('PASS: eight package notice drafts, reference texts identified separately; no clearance asserted')


if __name__ == '__main__':
    assemble(Path(sys.argv[1]))
