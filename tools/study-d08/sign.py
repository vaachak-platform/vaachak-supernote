"""Local-only dedicated Study signing. No Gradle access to credentials."""
import getpass
import os
from pathlib import Path
import re
import subprocess as sp
import sys
import tempfile
import warnings
from verify import blob, need, sdk, sha, verify

ALIAS = 'vaachak-supernote-study'
KEYROOT = Path.home()/'.vaachak-signing'/ALIAS
NAME = 'study-release.p12'


def password(confirm=False):
    need(sys.stdin.isatty(), 'Signing requires an interactive Terminal')
    with warnings.catch_warnings():
        warnings.simplefilter('error', getpass.GetPassWarning)
        p = getpass.getpass('Dedicated Study PKCS12 password (hidden): ')
        need(len(p) >= 16 and p.isascii() and p.isprintable() and p == p.strip(),
             'Use at least 16 printable ASCII characters without surrounding spaces')
        if confirm:
            need(p == getpass.getpass('Confirm password: '), 'Passwords differ')
    return p


def keytool(args, secret):
    result = sp.run(['keytool', *args], input=secret.encode(), capture_output=True)
    need(result.returncode == 0, 'keytool failed. Verify JDK, password and key path. No key replacement.')
    return result.stdout


def export(key, pw):
    cert = keytool(['-exportcert', '-alias', ALIAS, '-storetype', 'PKCS12', '-keystore', key], pw+'\n')
    need(len(cert) > 500 and cert[0] == 48, 'Invalid certificate')
    return cert


def generate(root, pw):
    need(not root.parent.is_symlink() and not os.path.lexists(root), 'Key folder already present. Never overwrite it.')
    root.mkdir(mode=0o700, parents=True)
    key = root/NAME
    keytool(['-genkeypair', '-storetype', 'PKCS12', '-alias', ALIAS, '-keyalg', 'RSA', '-keysize', '4096',
             '-sigalg', 'SHA256withRSA', '-validity', '12000', '-dname', 'CN=Vaachak Study for Supernote',
             '-keystore', key], pw+'\n'+pw+'\n')
    key.chmod(0o600)
    cert = export(key, pw)
    (root/'public.der').write_bytes(cert)
    (root/'certificate.sha256').write_text(blob(cert)+'\n')
    return blob(cert)


def pinned(root):
    need(not root.parent.is_symlink() and root.is_dir() and not root.is_symlink() and
         root.stat().st_mode & 0o077 == 0, 'Expected private dedicated key folder')
    for name in [NAME, 'public.der', 'certificate.sha256']:
        p = root/name
        need(p.is_file() and not p.is_symlink() and p.stat().st_uid == os.getuid(), 'Unsafe key file')
    need((root/NAME).stat().st_mode & 0o077 == 0, 'Key must be private')
    pin = (root/'certificate.sha256').read_text().strip()
    need(re.fullmatch('[0-9a-f]{64}', pin) and sha(root/'public.der') == pin, 'Public certificate change')
    return pin


def unlock():
    if not os.path.lexists(KEYROOT):
        print('New dedicated signing key will be stored outside this project in', KEYROOT)
        need(input('Type CREATE STUDY KEY to proceed: ') == 'CREATE STUDY KEY', 'Key creation cancelled')
        pw = password(True)
        generate(KEYROOT, pw)
    else:
        print('Using existing dedicated key at', KEYROOT)
        pinned(KEYROOT)
        pw = password()
    pin = pinned(KEYROOT)
    need(blob(export(KEYROOT/NAME, pw)) == pin, 'Signing key changed')
    print('Study certificate SHA-256', pin)
    print('Keep a secure offline backup of the key directory. Keep the password separately.')
    need(input('Verify the fingerprint and type SIGN STUDY to sign both private builds: ') == 'SIGN STUDY',
         'Signing cancelled')
    return pin, pw


def sign(unsigned, dst, code, native, assets, pin, password_text):
    need(not os.path.lexists(dst), 'Signed output already present')
    pack = verify(unsigned, code, native, assets)
    _, _, tools = sdk()
    with tempfile.TemporaryDirectory(dir=dst.parent) as temp:
        aligned = Path(temp)/'aligned.apk'
        output = Path(temp)/'signed.apk'
        sp.run([tools/'zipalign', '-p', '4', unsigned, aligned], check=True)
        cmd = [tools/'apksigner', 'sign', '--ks', KEYROOT/NAME, '--ks-type', 'PKCS12',
               '--ks-key-alias', ALIAS, '--ks-pass', 'stdin', '--key-pass', 'stdin',
               '--v1-signing-enabled', 'false', '--v2-signing-enabled', 'true',
               '--v3-signing-enabled', 'true', '--v4-signing-enabled', 'false',
               '--out', output, aligned]
        result = sp.run(cmd, input=((password_text+'\n')*2).encode(), capture_output=True)
        need(result.returncode == 0, 'Local apksigner signing failed. No password or stderr logged.')
        need(verify(output, code, native, assets, pin) == pack, 'APK payload changed during signing')
        os.link(output, dst)
    return sha(dst)
