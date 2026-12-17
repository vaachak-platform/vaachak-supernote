#!/usr/bin/env python3
import hashlib, os, pathlib, struct, subprocess, sys, zipfile
apk=pathlib.Path(sys.argv[1]); sdk=pathlib.Path(os.environ.get('ANDROID_HOME') or os.environ['ANDROID_SDK_ROOT'])
aapts=sorted(sdk.glob('build-tools/*/aapt'),reverse=True); assert aapts, 'aapt missing'
aapt=str(aapts[0]); info=subprocess.check_output([aapt,'dump','badging',str(apk)],text=True)
assert "package: name='org.vaachak.supernote.study.readerqa'" in info
assert "sdkVersion:'27'" in info
assert "targetSdkVersion:'34'" in info
assert "launchable-activity: name='dev.jraghavan.inkread.StudyHomeActivity'" in info
for denied in ['android.permission.INTERNET','android.permission.REQUEST_INSTALL_PACKAGES','android.permission.MANAGE_EXTERNAL_STORAGE','android.permission.READ_EXTERNAL_STORAGE','android.permission.WRITE_EXTERNAL_STORAGE','com.ratta.supernote.knowledge.permission']:
    assert denied not in info, denied
with zipfile.ZipFile(apk) as z:
    assert {"assets/study-license/LICENSE", "assets/study-license/LICENSES-3RDPARTY.md", "assets/study-license/VAACHAK-STUDY-MIT.txt"} <= set(z.namelist())
    libs={p for p in z.namelist() if p.startswith('lib/') and p.endswith('.so')}
    assert libs=={'lib/arm64-v8a/libreader.so','lib/arm64-v8a/libpdfium.so'},libs
    for lib in libs:
        data=z.read(lib);assert data[:4]==b'\x7fELF' and data[4:6]==b'\x02\x01' and struct.unpack_from('<H',data,18)[0]==183
    assert hashlib.sha256(z.read('lib/arm64-v8a/libpdfium.so')).hexdigest()=='d043f50a7ab42c91b6dfa98a1bcbd64b77cf27532991f331318a357bcf7cb363'
print('PASS: isolated API 27 APK, arm64 reader/PDFium, prohibited permissions absent')
print('APK sha256:',hashlib.sha256(apk.read_bytes()).hexdigest())
