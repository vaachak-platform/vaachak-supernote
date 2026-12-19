#!/usr/bin/env python3
"""Record exact published crate source identity for unresolved notice reviews. No legal waiver."""
import json
import re
import sys
from pathlib import Path


def review(assurance, metadata):
    rows = assurance['registry_notice_inventory']
    missing = sorted(f"{p['name']}@{p['version']}" for p in rows if p['needs_notice_review'])
    if missing != sorted(assurance['notice_review_required']):
        raise ValueError('Notice review inventory mismatch')
    by_id = {f"{p['name']}@{p['version']}": p for p in metadata['packages'] if p.get('source')}
    reports = []
    for item in sorted(rows, key=lambda p: (p['name'], p['version'])):
        if not item['needs_notice_review']:
            continue
        key = f"{item['name']}@{item['version']}"
        package = by_id[key]
        if package['license'] != item['license']:
            raise ValueError('Notice license metadata mismatch')
        root = Path(package['manifest_path']).parent
        vcs = root / '.cargo_vcs_info.json'
        row = {'package': key, 'checksum': item['checksum'], 'license': item['license'],
               'repository': package.get('repository'), 'status': 'review-required'}
        try:
            if root.name != f"{item['name']}-{item['version']}" or vcs.is_symlink() or vcs.stat().st_size > 16_384:
                raise ValueError('Unexpected registry source metadata')
            data = json.loads(vcs.read_text())
            commit = data.get('git', {}).get('sha1')
            subpath = data.get('path_in_vcs', '')
            if not isinstance(commit, str) or not re.fullmatch('[0-9a-f]{40}', commit):
                raise ValueError('Missing exact source commit')
            if not isinstance(subpath, str) or subpath.startswith('/') or '\\' in subpath or '..' in subpath.split('/'):
                raise ValueError('Invalid source package path')
            row.update({'source_commit': commit, 'path_in_vcs': subpath,
                        'dirty': data.get('git', {}).get('dirty', False)})
        except (OSError, ValueError, TypeError, AttributeError) as exc:
            row['source_metadata_unavailable'] = type(exc).__name__
        reports.append(row)
    return {'status': 'legal-review-required' if reports else 'no missing named notices reported; legal review still required',
            'scope': 'published crate VCS metadata only; upstream license texts and completeness not certified',
            'packages': reports}


if __name__ == '__main__':
    source, metadata, dest = map(Path, sys.argv[1:])
    report = review(json.loads(source.read_text()), json.loads(metadata.read_text()))
    dest.write_text(json.dumps(report, indent=2) + '\n')
    print('Collected exact source notice provenance; legal review remains mandatory')
