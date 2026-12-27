"""D08 production artifact policy for CI and the independent Mac signer."""
import hashlib
import json
import os
from pathlib import Path
import re
import struct
import subprocess as sp
import sys
import xml.etree.ElementTree as ET
import zipfile

APP = 'org.vaachak.supernote.study'
LABEL = 'Vaachak Study'
VERSIONS = {1: '1.0.0-rc1', 2: '1.0.0'}
HOME = 'dev.jraghavan.inkread.StudyHomeActivity'
READER = 'dev.jraghavan.inkread.ReaderActivity'
LIBS = ('libreader.so', 'libpdfium.so')
LICENSES = ('LICENSE', 'LICENSES-3RDPARTY.md', 'VAACHAK-STUDY-MIT.txt')
A = '{http://schemas.android.com/apk/res/android}'


def need(value, message):
    if not value:
        raise ValueError(message)


def sha(path):
    with path.open('rb') as f:
        return hashlib.file_digest(f, 'sha256').hexdigest()


def blob(data):
    return hashlib.sha256(data).hexdigest()


def sdk():
    root = Path(os.environ.get('ANDROID_HOME') or os.environ.get('ANDROID_SDK_ROOT')
                or Path.home() / 'Library/Android/sdk')
    versions = [p for p in (root/'build-tools').glob('*') if re.fullmatch(r'\d+\.\d+\.\d+', p.name)
                and all((p/name).is_file() for name in ('apksigner', 'zipalign', 'aapt'))]
    analyzer = root/'cmdline-tools/latest/bin/apkanalyzer'
    need(root.is_absolute() and analyzer.is_file() and versions, 'Android SDK tools missing')
    return root, analyzer, max(versions, key=lambda p: tuple(map(int, p.name.split('.'))))


def manifest(xml, code):
    root = ET.fromstring(xml)
    need(root.get('package') == APP and root.get(A+'versionCode') == str(code) and
         root.get(A+'versionName') == VERSIONS[code] and not root.get(A+'sharedUserId')
         and not root.get('split') and not root.get(A+'versionCodeMajor'), 'Wrong production identity')
    sdk_node, = root.findall('uses-sdk')
    need(sdk_node.get(A+'minSdkVersion') == '27' and sdk_node.get(A+'targetSdkVersion') == '34',
         'Unexpected SDKs')
    need(not root.findall('instrumentation'), 'Instrumentation in production')
    permission = APP + '.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION'
    for node in root:
        if node.tag.startswith('uses-permission') or node.tag == 'permission':
            need(node.get(A+'name') == permission, 'Unexpected permission ' + str(node.get(A+'name')))
            if node.tag == 'permission':
                need(node.get(A+'protectionLevel') in ('signature', '2', '0x00000002', '0x2'), 'Permission protection')
    app, = root.findall('application')
    need(app.get(A+'label') == LABEL and app.get(A+'icon') and
         all(app.get(A+k, 'false') == 'false' for k in ('debuggable', 'testOnly', 'allowTaskReparenting')) and
         all(app.get(A+k) == 'false' for k in ('allowBackup', 'usesCleartextTraffic')),
         'Label, icon, debug, backup or network policy')
    acts = app.findall('activity')
    need(len(acts) == 2 and {a.get(A+'name') for a in acts} == {HOME, READER} and
         not app.findall('activity-alias') and not app.findall('service'), 'Unexpected component')
    for node in acts:
        home = node.get(A+'name') == HOME
        need(node.get(A+'exported') == str(home).lower(), 'Activity export drift')
        if home:
            need(any(f.find("action[@"+A+"name='android.intent.action.MAIN']") is not None and
                     f.find("category[@"+A+"name='android.intent.category.LAUNCHER']") is not None
                     for f in node.findall('intent-filter')), 'Launcher missing')
    for node in app.findall('receiver'):
        need(node.get(A+'name') == 'androidx.profileinstaller.ProfileInstallReceiver' and
             node.get(A+'permission') == 'android.permission.DUMP', 'Unexpected receiver')
    for node in app.findall('provider'):
        need(node.get(A+'name') == 'androidx.startup.InitializationProvider' and
             node.get(A+'exported') == 'false' and node.get(A+'authorities') == APP+'.androidx-startup',
             'Unexpected provider')


def license_file(assets, name):
    if name == 'LICENSES-3RDPARTY.md':
        return assets.parents[2]/'release/assets/study-license'/name
    return assets/name


def payload(apk, native, assets):
    with zipfile.ZipFile(apk) as z:
        names = z.namelist()
        need(len(names) == len(set(names)) and z.testzip() is None and 'classes.dex' in names and
             'AndroidManifest.xml' in names, 'Invalid APK inventory')
        need({n for n in names if n.endswith('.so')} == {'lib/arm64-v8a/'+n for n in LIBS},
             'Native library inventory drift')
        for name in LIBS:
            data = z.read('lib/arm64-v8a/'+name)
            need(data[:6] == b'\x7fELF\x02\x01' and struct.unpack_from('<H', data, 18)[0] == 183 and
                 blob(data) == native[name], 'Native architecture or digest mismatch '+name)
        for name in LICENSES:
            need(z.read('assets/study-license/'+name) == license_file(assets, name).read_bytes(), 'License drift '+name)
        return {n: blob(z.read(n)) for n in names}


def certificate(output, pin):
    hashes = re.findall(r'(?im)^(?:Signer #\d+|V\d+ Signer:)\s+certificate SHA-256 digest:\s*([a-f0-9]{64})\s*$', output)
    need(re.fullmatch('[0-9a-f]{64}', pin) and len(hashes) == 1 and hashes[0].lower() == pin and
         'android debug' not in output.lower() and
         re.search(r'(?mi)^Verified using v2 scheme.*:\s*true\s*$', output), 'Missing pinned single v2 signer')


def verify(apk, code, native, assets, pin=None):
    _, analyzer, tools = sdk()
    manifest(sp.check_output([analyzer, 'manifest', 'print', apk]), code)
    info = sp.check_output([tools/'aapt', 'dump', 'badging', apk], text=True)
    need("package: name='"+APP+"'" in info and "launchable-activity: name='"+HOME+"'" in info
         and 'application-debuggable' not in info, 'APK badging mismatch')
    signer = tools/'apksigner'
    if pin:
        sp.run([signer, 'verify', apk], check=True)
        output = sp.check_output([signer, 'verify', '--min-sdk-version', '27', '--max-sdk-version', '27',
                                  '--verbose', '--print-certs', apk], text=True)
        certificate(output, pin)
        sp.run([tools/'zipalign', '-c', '4', apk], check=True, stdout=sp.DEVNULL)
    else:
        check = sp.run([signer, 'verify', apk], capture_output=True, text=True)
        need(check.returncode == 1 and 'DOES NOT VERIFY' in check.stderr + check.stdout,
             'Expected unsigned APK before external signing')
        with zipfile.ZipFile(apk) as z:
            need(not any(re.match(r'(?i)^META-INF/.*\.(SF|RSA|DSA|EC)$', s) for s in z.namelist()),
                 'Unexpected signature in unsigned input')
    return payload(apk, native, assets)


if __name__ == '__main__':
    root = Path(__file__).resolve().parents[2] / 'study-reader'
    src = root/'app/src/main'
    native = {name: sha(src/'jniLibs/arm64-v8a'/name) for name in LIBS}
    apk = root/'app/build/outputs/apk/release/app-release-unsigned.apk'
    verify(apk, 2, native, src/'assets/study-license')
    print(json.dumps(dict(application_id=APP, version=VERSIONS[2], code=2, native=native,
                          unsigned_sha256=sha(apk), status='UNSIGNED_CI_ONLY'), indent=2))
