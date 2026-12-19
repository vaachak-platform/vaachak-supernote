#!/usr/bin/env python3
"""Stage one regular libpdfium.so member from a pinned release. Fail on missing asset digest."""
import hashlib, json, os, shutil, sys, tarfile, tempfile, urllib.request
from pathlib import Path
TAG='chromium/7881'
ANDROID_SHA='d043f50a7ab42c91b6dfa98a1bcbd64b77cf27532991f331318a357bcf7cb363'
ANDROID_ARCHIVE_SHA='sha256:16d23bb86c4188d59326dc509938f59df3c417ecfdd3d2ca2f160dc5bd49a839'
mode, output=sys.argv[1:]; output=Path(output)
asset_name={'host':'pdfium-linux-x64.tgz','android':'pdfium-android-arm64.tgz'}[mode]
url='https://api.github.com/repos/bblanchon/pdfium-binaries/releases/tags/chromium%2F7881'
request=urllib.request.Request(url,headers={'Accept':'application/vnd.github+json','User-Agent':'VaachakStudyCI'})
token=os.environ.get('GH_TOKEN')
if os.environ.get('GITHUB_ACTIONS')=='true' and not token:
    raise RuntimeError('Missing GitHub Actions token for PDFium release metadata')
if token:
    request.add_unredirected_header('Authorization','Bearer '+token)
with urllib.request.urlopen(request,timeout=60) as f:
    release=json.load(f)
assert release['tag_name']==TAG
assets=[a for a in release['assets'] if a['name']==asset_name]; assert len(assets)==1
asset=assets[0]; digest=asset.get('digest',''); assert digest and digest.startswith('sha256:')
if mode=='android': assert digest==ANDROID_ARCHIVE_SHA
assert asset['browser_download_url'].startswith('https://github.com/bblanchon/pdfium-binaries/releases/download/')
with tempfile.TemporaryDirectory() as d:
    tar=Path(d)/'pdfium.tgz'; h=hashlib.sha256(); count=0
    with urllib.request.urlopen(asset['browser_download_url'],timeout=120) as f, tar.open('wb') as out:
        while True:
            block=f.read(1024*1024)
            if not block: break
            count+=len(block); assert count<=100*1024*1024
            h.update(block);out.write(block)
    assert count==asset['size'] and 'sha256:'+h.hexdigest()==digest
    with tarfile.open(tar) as t:
        members=[m for m in t.getmembers() if m.isfile() and Path(m.name).name=='libpdfium.so'];assert len(members)==1 and members[0].size<100*1024*1024
        with t.extractfile(members[0]) as f: data=f.read()
        if mode=='android': assert hashlib.sha256(data).hexdigest()==ANDROID_SHA
        output.parent.mkdir(parents=True,exist_ok=True); output.write_bytes(data)
        notice_dir=output.parent/'pdfium-notices'; notice_dir.mkdir(exist_ok=True)
        for i,m in enumerate(t.getmembers()):
            if m.isfile() and m.size<5*1024*1024 and ('license' in m.name.lower() or 'notice' in m.name.lower()):
                with t.extractfile(m) as f: (notice_dir/f'{i}-{Path(m.name).name}').write_bytes(f.read())
        (notice_dir/'artifact.json').write_text(json.dumps({'tag':TAG,'asset':asset_name,'archive_digest':digest,'library_sha256':hashlib.sha256(data).hexdigest()},indent=2))
print('PASS:',mode,output)
