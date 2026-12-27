#!/usr/bin/env python3
"""Bind build metadata to the two pinned archives; record unresolved ancestry explicitly."""
import importlib.util
import json
from pathlib import Path
import re
import sys
import tarfile


def load_pin():
    spec = importlib.util.spec_from_file_location('pin', Path(__file__).resolve().parents[2] / 'tools/study-reader-pdfium.py')
    pin = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(pin)
    return pin


def fields(text, separator):
    result = {}
    for line in text.splitlines():
        key, value = line.split(separator, 1)
        key, value = key.strip(), value.strip()
        if not re.fullmatch(r'[A-Za-z0-9_]+', key) or key in result:
            raise ValueError('Invalid or duplicate build field')
        result[key] = value
    return result


def inspect(mode, archive):
    pin = load_pin()
    asset, digest, machine = pin.ASSETS[mode]
    library, notices = pin.read_archive(archive, digest, machine)
    metadata = {}
    with tarfile.open(archive, 'r:gz') as tar:
        for name in ('VERSION', 'args.gn'):
            members = [m for m in tar.getmembers() if m.name == name]
            if len(members) != 1 or not members[0].isfile() or not 0 < members[0].size <= 16384:
                raise ValueError('Missing or ambiguous pinned build metadata')
            with tar.extractfile(members[0]) as stream:
                metadata[name] = stream.read().decode('ascii')
    version = fields(metadata['VERSION'], '=')
    flags = fields(metadata['args.gn'], '=')
    expected = {'pdf_enable_v8': 'false', 'pdf_enable_xfa': 'false',
                'pdf_is_standalone': 'true', 'pdf_use_partition_alloc': 'false',
                'target_cpu': '"x64"' if mode == 'host' else '"arm64"',
                'target_os': '"linux"' if mode == 'host' else '"android"'}
    if version != {'MAJOR': '161', 'MINOR': '0', 'BUILD': '8206', 'PATCH': '0'} or any(
            flags.get(key) != value for key, value in expected.items()):
        raise ValueError('Pinned PDFium build identity changed')
    return {'asset': asset, 'archive_sha256': digest, 'library_sha256': pin.sha(library),
            'version': version, 'flags': flags, 'notices_sha256': {k: pin.sha(v) for k,v in notices.items()}}


def compare(host, android):
    return {'host': inspect('host', host), 'android': inspect('android', android),
            'advisory_status': {c: 'exact patch ancestry and applicability unresolved' for c in (
                'CVE-2026-110155', 'CVE-2026-118345', 'CVE-2026-121179',
                'CVE-2026-148027', 'CVE-2026-147964', 'CVE-2026-153142')},
            'scope': 'Verified archive build metadata, not vulnerability clearance or linked dependency SBOM'}


if __name__ == '__main__':
    host, android, output = map(Path, sys.argv[1:])
    output.write_text(json.dumps(compare(host, android), indent=2) + '\n')
    print('PASS: R2 pinned host/Android build metadata; security review remains open')
