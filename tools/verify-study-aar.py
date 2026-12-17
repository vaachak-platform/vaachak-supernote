#!/usr/bin/env python3
"""Check AAR ABI, native ELF architecture, and lack of permissions. Not a runtime test."""
import io
import struct
import sys
import xml.etree.ElementTree as ET
import zipfile

with zipfile.ZipFile(sys.argv[1]) as archive:
    libs = [name for name in archive.namelist() if name.endswith('.so')]
    assert libs == ['jni/arm64-v8a/libvaachak_native.so'], libs
    binary = archive.read(libs[0])
    assert binary[:6] == b'\x7fELF\x02\x01', 'Expected little-endian ELF64'
    assert struct.unpack_from('<H', binary, 18)[0] == 183, 'Expected AArch64'
    assert struct.unpack_from('<H', binary, 16)[0] == 3, 'Expected shared object'
    root = ET.fromstring(archive.read('AndroidManifest.xml'))
    ns = '{http://schemas.android.com/apk/res/android}'
    sdk = root.find('uses-sdk')
    assert sdk is not None and sdk.get(ns + 'minSdkVersion') == '27'
    assert not any(child.tag.startswith('uses-permission') for child in root)
    assert root.find('application') is None or not list(root.find('application')), 'No app components allowed'
    with zipfile.ZipFile(io.BytesIO(archive.read('classes.jar'))) as classes:
        assert 'org/vaachak/supernote/nativebridge/NativeBridge.class' in classes.namelist()
print('PASS: arm64 ELF64 AAR, API 27 manifest, JNI class, no permissions or components')
