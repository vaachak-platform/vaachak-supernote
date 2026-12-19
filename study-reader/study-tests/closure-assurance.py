#!/usr/bin/env python3
"""D07 closure: Maven OSV and registry notice evidence, independently collected."""
import argparse
import datetime
import hashlib
import importlib.util
import json
import re
import zipfile
from pathlib import Path

spec = importlib.util.spec_from_file_location('qualification', Path(__file__).with_name('qualify-reader.py'))
q = importlib.util.module_from_spec(spec)
spec.loader.exec_module(q)
CONFIGS = {'debugRuntimeClasspath', 'releaseRuntimeClasspath', 'debugUnitTestRuntimeClasspath'}


def maven_inventory(data):
    q.require(isinstance(data, dict) and set(data) == CONFIGS, 'Incomplete Maven configurations')
    combined = set()
    for config, value in data.items():
        q.require(set(value) == {'modules', 'artifacts'}, f'Unknown inventory shape {config}')
        modules = set()
        for item in value['modules']:
            name, version = item['name'], item['version']
            q.require(re.fullmatch(r'[A-Za-z0-9_.-]+:[A-Za-z0-9_.-]+', name) and
                      re.fullmatch(r'[A-Za-z0-9_.+-]+', version), 'Invalid resolved Maven identity')
            q.require((name, version) not in modules, 'Duplicate Maven module')
            modules.add((name, version))
        q.require(modules and value['artifacts'], f'Empty resolved Maven graph {config}')
        for artifact in value['artifacts']:
            q.require((artifact['name'], artifact['version']) in modules and
                      re.fullmatch('[0-9a-f]{64}', artifact['sha256']) and
                      Path(artifact['file']).name == artifact['file'], 'Unmatched or malformed Maven artifact')
        combined.update(modules)
    return [{'name': name, 'version': version} for name, version in sorted(combined)]


def maven_scan(packages, query=q.query_osv):
    def maven_query(queries):
        return query([{**row, 'package': {**row['package'], 'ecosystem': 'Maven'}} for row in queries])
    return q.scan(packages, maven_query)


def notices(lock, metadata, archive):
    rows, missing = q.inventory(lock, metadata)
    q.require(not missing, 'Missing registry metadata')
    manifests = {(p['name'], p['version']): p for p in json.loads(metadata.read_text())['packages'] if p.get('source')}
    report = []
    total_bytes = 0
    with zipfile.ZipFile(archive, 'w', compression=zipfile.ZIP_DEFLATED, strict_timestamps=False) as out:
        for row in rows:
            p = manifests[(row['name'], row['version'])]
            root = Path(p['manifest_path']).parent.resolve(strict=True)
            q.require(root.is_dir() and root.name == f"{row['name']}-{row['version']}", 'Unexpected Cargo registry package path')
            files = []
            explicit = p.get('license_file')
            explicit_path = (root / explicit).resolve() if explicit else None
            for f in sorted(root.rglob('*')):
                if not f.is_file() or f.is_symlink():
                    continue
                resolved = f.resolve()
                q.require(resolved.is_relative_to(root), 'Notice path escaped package')
                name = f.name.lower()
                named = any(word in name for word in ('license', 'licence', 'copying', 'notice', 'copyright', 'unlicense'))
                direct = explicit_path == resolved
                support = f.parent == root and (name.startswith('readme') or name in ('cargo.toml', 'cargo.toml.orig'))
                if not (named or direct or support):
                    continue
                q.require(f.stat().st_size <= 8 * 1024 * 1024, 'Oversized notice evidence')
                data = f.read_bytes()
                total_bytes += len(data)
                q.require(total_bytes <= 64 * 1024 * 1024, 'Notice archive exceeds bound')
                member = f"{row['name']}-{row['version']}/{f.relative_to(root).as_posix()}"
                out.writestr(member, data)
                files.append({'path': member, 'sha256': hashlib.sha256(data).hexdigest(), 'kind': 'notice' if named or direct else 'supporting'})
            q.require(any(f['path'].endswith('/Cargo.toml') for f in files), 'Missing manifest evidence')
            report.append({**row, 'files': files, 'needs_notice_review': not any(f['kind'] == 'notice' for f in files)})
    # Independently verify actual archived bytes.
    with zipfile.ZipFile(archive) as src:
        expected = {f['path']: f['sha256'] for row in report for f in row['files']}
        q.require(len(expected) == len(src.namelist()) and set(expected) == set(src.namelist()), 'Notice archive inventory mismatch')
        for path, digest in expected.items():
            q.require(hashlib.sha256(src.read(path)).hexdigest() == digest, 'Notice archive digest mismatch')
    return report


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument('maven', type=Path)
    parser.add_argument('lock', type=Path)
    parser.add_argument('metadata', type=Path)
    parser.add_argument('output', type=Path)
    args = parser.parse_args()
    args.output.mkdir(parents=True, exist_ok=True)
    report = {'timestamp_utc': datetime.datetime.now(datetime.timezone.utc).isoformat(), 'errors': []}
    try:
        report['maven_inventory'] = maven_inventory(json.loads(args.maven.read_text()))
        report['maven_osv_findings'] = maven_scan(report['maven_inventory'])
        q.require(not report['maven_osv_findings'], 'Maven advisory findings: review and remediate; no suppression')
    except Exception as exc:
        report['errors'].append(f'Maven: {exc}')
    try:
        report['registry_notice_inventory'] = notices(args.lock, args.metadata, args.output / 'registry-notices.zip')
        report['notice_review_required'] = [f"{p['name']}@{p['version']}" for p in report['registry_notice_inventory'] if p['needs_notice_review']]
    except Exception as exc:
        report['errors'].append(f'Notices: {exc}')
    report['status'] = 'fail' if report['errors'] else 'automated-evidence-pass; legal notice review remains open'
    (args.output / 'closure-assurance.json').write_text(json.dumps(report, indent=2) + '\n')
    q.require(not report['errors'], '; '.join(report['errors']))
    print(report['status'])


if __name__ == '__main__':
    main()
