#!/usr/bin/env python3
"""Collect commit- and blob-pinned upstream license evidence without waiving legal review."""
import hashlib
import json
import re
import sys
import time
import urllib.request
import urllib.error
import ssl
import zipfile
from pathlib import Path, PurePosixPath

MAX_FILE = 128 * 1024


def require(ok, message):
    if not ok:
        raise ValueError(message)


def git_blob(data):
    return hashlib.sha1(f'blob {len(data)}\0'.encode() + data).hexdigest()


def download(url):
    for attempt in range(3):
        try:
            request = urllib.request.Request(url, headers={'User-Agent': 'VaachakStudyCI'})
            with urllib.request.urlopen(request, timeout=30) as response:
                data = response.read(MAX_FILE + 1)
            require(0 < len(data) <= MAX_FILE, 'Invalid upstream evidence size')
            return data
        except OSError:
            if attempt == 2:
                raise
            time.sleep(2 ** attempt)


CACHE = Path(__file__).with_name("r02-pinned-notices.zip")
CACHE_HASH = "5396b44d9f544ef1df6fd9471979ccc0e49d21376e075d519a379a371d38764e"

def pinned_fallback(url, member, expected):
    try:
        return download(url)
    except urllib.error.HTTPError as exc:
        if exc.code not in (408, 429, 500, 502, 503, 504):
            raise
    except urllib.error.URLError as exc:
        if isinstance(exc.reason, ssl.SSLError):
            raise
    except ssl.SSLError:
        raise
    except (TimeoutError, ConnectionError):
        pass
    require(hashlib.sha256(CACHE.read_bytes()).hexdigest() == CACHE_HASH, "Notice fallback changed")
    with zipfile.ZipFile(CACHE) as cached:
        require(cached.namelist().count(member) == 1 and cached.getinfo(member).file_size <= MAX_FILE,
                "Missing or duplicate pinned notice")
        raw = cached.read(member)
    require(git_blob(raw) == expected, "Wrong fallback blob")
    print("Pinned notice fallback used", member)
    return raw


def collect(pins, provenance, target, fetch=None):
    actual = provenance['packages']
    require(len(pins) == len(actual) == 8, 'Unexpected outstanding notice inventory')
    actual_by_name = {row['package']: row for row in actual}
    require(len(actual_by_name) == 8 and {row['package'] for row in pins} == set(actual_by_name), 'Notice identities differ')
    results = []
    with zipfile.ZipFile(target, 'w', compression=zipfile.ZIP_DEFLATED) as archive:
        for pin in pins:
            key = pin['package']
            require(re.fullmatch(r'[A-Za-z0-9_.-]+@[A-Za-z0-9_.+-]+', key), 'Invalid package name')
            require({k: v for k, v in pin.items() if k != 'files'} == actual_by_name[key], 'Source metadata changed: ' + key)
            require(pin['dirty'] is False and re.fullmatch('[0-9a-f]{40}', pin['source_commit']), 'Unverified source revision')
            repo = re.fullmatch(r'https://github\.com/([A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+)', pin['repository'])
            require(repo is not None and pin['files'], 'Unverified repository or empty evidence')
            rows = []
            for item in pin['files']:
                path = item['path']
                require(re.fullmatch(r'[A-Za-z0-9_./-]+', path) and not path.startswith('/') and
                        '..' not in PurePosixPath(path).parts and item['kind'] in ('license', 'supporting'), 'Invalid source path')
                url = f"https://raw.githubusercontent.com/{repo[1]}/{pin['source_commit']}/{path}"
                data = (fetch(url) if fetch is not None else
                        pinned_fallback(url, f'{key}/{path}', item['blob_sha']))
                require(0 < len(data) <= MAX_FILE and git_blob(data) == item['blob_sha'], 'Source blob mismatch: ' + key)
                name = f'{key}/{path}'
                require(name not in archive.namelist(), 'Duplicate source evidence')
                archive.writestr(name, data)
                rows.append({**item, 'archive_path': name, 'url': url, 'sha256': hashlib.sha256(data).hexdigest()})
            results.append({'package': key, 'license': pin['license'], 'source_commit': pin['source_commit'],
                            'status': 'upstream-text-collected; review-required' if any(r['kind'] == 'license' for r in rows)
                            else 'supporting-only; full-license-and-review-required', 'files': rows})
    with zipfile.ZipFile(target) as archive:
        for row in results:
            for item in row['files']:
                require(hashlib.sha256(archive.read(item['archive_path'])).hexdigest() == item['sha256'], 'Archive integrity mismatch')
    return {'status': 'evidence-collected; legal-review-required', 'packages': results}


if __name__ == '__main__':
    source, out = map(Path, sys.argv[1:])
    pins = json.loads(Path(__file__).with_name('assurance-notice-pins.json').read_text())
    report = collect(pins, json.loads(source.read_text()), out / 'upstream-notices.zip')
    (out / 'upstream-notices.json').write_text(json.dumps(report, indent=2) + '\n')
    print('PASS: pinned upstream notice evidence collected; all legal reviews retained')
