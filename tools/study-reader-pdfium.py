#!/usr/bin/env python3
"""Stage PDFium from exact pinned release archives; never extract arbitrary members."""
import hashlib
import json
import os
import shutil
import struct
import sys
import tarfile
import tempfile
import urllib.request
from pathlib import Path

TAG = 'chromium/8206'
RELEASE_ID = 475880294
ASSET_IDENTITIES = {'host': (857447596, 4047501), 'android': (857447272, 3611432)}
ASSETS = {
    'host': ('pdfium-linux-x64.tgz', 'd9a0530e58ba813240eb699ad47c1c699e4dd6f967941b4a76ca1e9e61f38d89', 62),
    'android': ('pdfium-android-arm64.tgz', 'd8112248d71d55a8a6d95377ae3fb9a683fdc795f29577d41c11fc6d9646ff9f', 183),
}
MAX_ARCHIVE = 100 * 1024 * 1024
MAX_MEMBERS = 4096
MAX_UNPACKED = 200 * 1024 * 1024


def require(ok, message):
    if not ok:
        raise ValueError(message)


def sha(data):
    return hashlib.sha256(data).hexdigest()


def read_archive(path, expected_digest, machine):
    """Verify compressed bytes before decoding; return library and bounded notice bytes."""
    require(path.is_file() and 0 < path.stat().st_size <= MAX_ARCHIVE, 'Invalid archive size')
    require(sha(path.read_bytes()) == expected_digest, 'Pinned archive digest mismatch')
    library = None
    notices = {}
    total = 0
    count = 0
    with tarfile.open(path, 'r:gz') as archive:
        for member in archive:
            count += 1
            total += max(0, member.size)
            require(count <= MAX_MEMBERS and total <= MAX_UNPACKED, 'Archive expansion limit')
            if not member.isfile():
                continue
            name = Path(member.name).name
            is_library = name == 'libpdfium.so'
            is_notice = 'license' in member.name.lower() or 'notice' in member.name.lower()
            if not (is_library or is_notice):
                continue
            require(0 < member.size <= (MAX_ARCHIVE if is_library else 5 * 1024 * 1024), 'Invalid member size')
            with archive.extractfile(member) as stream:
                data = stream.read(member.size + 1)
            require(len(data) == member.size, 'Truncated archive member')
            if is_library:
                require(library is None, 'Multiple library members')
                require(len(data) >= 64 and data[:6] == b'\x7fELF\x02\x01' and
                        struct.unpack_from('<H', data, 18)[0] == machine, 'Wrong PDFium ELF architecture')
                library = data
            else:
                notices[f'{count}-{name}'] = data
    require(library is not None and notices, 'Missing library or notices')
    return library, notices


def stage(mode, output):
    asset_name, expected, machine = ASSETS[mode]
    url = f'https://api.github.com/repos/bblanchon/pdfium-binaries/releases/{RELEASE_ID}'
    request = urllib.request.Request(url, headers={'Accept': 'application/vnd.github+json', 'User-Agent': 'VaachakStudyCI'})
    token = os.environ.get('GH_TOKEN')
    require(os.environ.get('GITHUB_ACTIONS') != 'true' or token, 'Missing Actions token for release metadata')
    if token:
        request.add_unredirected_header('Authorization', 'Bearer ' + token)
    with urllib.request.urlopen(request, timeout=60) as stream:
        raw = stream.read(2 * 1024 * 1024 + 1)
    require(len(raw) <= 2 * 1024 * 1024, 'Oversized release metadata')
    release = json.loads(raw)
    require(release['tag_name'] == TAG and release['id'] == RELEASE_ID and release.get('immutable') is True,
            'Wrong or mutable release')
    assets = [a for a in release['assets'] if a['name'] == asset_name]
    require(len(assets) == 1, 'Missing or duplicate release asset')
    asset = assets[0]
    require(asset.get('digest') == 'sha256:' + expected and
            (asset['id'], asset['size']) == ASSET_IDENTITIES[mode], 'Release asset differs from checked-in pin')
    url = asset['browser_download_url']
    require(url in {f'https://github.com/bblanchon/pdfium-binaries/releases/download/{tag}/{asset_name}'
                    for tag in (TAG, TAG.replace('/', '%2F'))}, 'Unexpected asset URL')
    require(0 < asset['size'] <= MAX_ARCHIVE, 'Invalid release asset size')
    with tempfile.TemporaryDirectory() as directory:
        archive = Path(directory) / 'pdfium.tgz'
        count = 0
        with urllib.request.urlopen(url, timeout=120) as stream, archive.open('wb') as out:
            while block := stream.read(1024 * 1024):
                count += len(block)
                require(count <= MAX_ARCHIVE and count <= asset['size'], 'Oversized asset')
                out.write(block)
        require(count == asset['size'], 'Release asset size mismatch')
        library, notices = read_archive(archive, expected, machine)
        output.parent.mkdir(parents=True, exist_ok=True)
        notice_dir = output.parent / 'pdfium-notices'
        # Each CI staging location is fresh; never reuse prior evidence.
        notice_dir.mkdir(exist_ok=False)
        for name, data in notices.items():
            (notice_dir / name).write_bytes(data)
        shutil.copyfile(archive, notice_dir / 'verified-release.tgz')
        (notice_dir / 'artifact.json').write_text(json.dumps({
            'tag': TAG, 'asset': asset_name, 'archive_digest': 'sha256:' + expected,
            'library_sha256': sha(library), 'asset_id': asset['id'], 'release_id': release['id'],
        }, indent=2) + '\n')
        output.write_bytes(library)
    print('PASS:', mode, output)


if __name__ == '__main__':
    mode, output = sys.argv[1:]
    stage(mode, Path(output))
