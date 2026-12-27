"""Opt-in A5 X update rehearsal. No uninstall, app clear, file removal or downgrade."""
import json
from pathlib import Path
import re
import subprocess as sp
import tempfile
from verify import APP, HOME, need, sha, sdk


def record(path, row):
    with path.open('x') as f:
        json.dump(row, f, indent=2)


class Supernote:
    def __init__(self, serial):
        self.adb = sdk()[0]/'platform-tools/adb'
        self.serial = serial

    def cmd(self, *args):
        return sp.check_output([self.adb, '-s', self.serial, *args], text=True, timeout=150).strip()

    def shell(self, *args):
        return self.cmd('shell', *args)

    def inventory(self):
        rows = sp.check_output([self.adb, 'devices'], text=True, timeout=20).splitlines()[1:]
        need([r.split() for r in rows if r.strip()] == [[self.serial, 'device']], 'Connect only the approved A5 X')
        need(self.shell('getprop', 'ro.product.model') == 'Supernote A5 X' and
             self.shell('getprop', 'ro.build.version.sdk') == '27' and
             'arm64-v8a' in self.shell('getprop', 'ro.product.cpu.abilist').split(',') and
             self.shell('am', 'get-current-user') == '0', 'Unexpected device or user')
        users = self.shell('pm', 'list', 'users')
        need(re.findall(r'UserInfo\{(\d+):', users) == ['0'], 'Multiple or unknown device users')
        lines = self.shell('pm', 'list', 'packages', '-u').splitlines()
        need('package:android' in lines and all(s.startswith('package:') for s in lines),
             'Cannot trust package inventory')
        return {s[8:] for s in lines}

    def fresh(self):
        packages = self.inventory()
        need(APP not in packages, 'Production identity already recorded. Stop and preserve its data.')
        return sorted(p for p in packages if p.startswith('org.vaachak.'))

    def inspect(self, apk):
        packages = self.inventory()
        need(APP in packages, 'No production package')
        result = self.shell('pm', 'path', APP)
        need(re.fullmatch('package:/data/app/'+re.escape(APP)+r'-[a-zA-Z0-9_+=-]+/base\.apk', result),
             'Split, invalid or foreign package path')
        with tempfile.TemporaryDirectory() as temp:
            pulled = Path(temp)/'installed.apk'
            self.cmd('pull', result[8:], str(pulled))
            need(sha(pulled) == sha(apk), 'Installed bytes differ from this exact signed APK')
        dump = self.shell('dumpsys', 'package', APP)
        ids = set(re.findall(r'(?m)^\s*userId=(\d+)\b', dump))
        need(len(ids) == 1 and int(next(iter(ids))) >= 10000, 'Unknown or ambiguous app UID')
        return dict(uid=next(iter(ids)), apk=sha(apk), package=APP,
                    retained=sorted(p for p in packages if p.startswith('org.vaachak.') and p != APP))

    def install(self, apk, replace):
        args = ['install'] + (['-r'] if replace else []) + [str(apk)]
        result = self.cmd(*args)
        need(result.splitlines()[-1:] == ['Success'], 'Installation failed. Keep evidence.')

    def launch(self):
        result = self.shell('am', 'start', '-W', '-n', APP+'/'+HOME)
        need('Status: ok' in result and 'Error:' not in result, 'Launcher failed. Keep evidence.')


def rehearse(dev, out, first, final, expected):
    need(not out.exists() and not out.is_symlink(), 'Rehearsal already reserved. No automatic retry.')
    before = dev.fresh()
    need([sha(first), sha(final)] == expected and expected[0] != expected[1], 'Build drift')
    print('Only the new production ID will be installed. Leave it installed. Use synthetic data only.')
    print('Keep the Supernote awake and unlocked. Both private builds have the dedicated Study signer.')
    need(input('Type INSTALL NEW STUDY to start: ') == 'INSTALL NEW STUDY', 'Stopped before installation')
    need(dev.fresh() == before and sha(first) == expected[0], 'State changed before installation')
    out.mkdir(mode=0o700)
    record(out/'before.json', dict(retained=before, hashes=expected))
    dev.install(first, False)
    initial = dev.inspect(first)
    need(initial['retained'] == before and initial['apk'] == expected[0], 'Initial install mismatch')
    record(out/'initial.json', initial)
    dev.launch()
    print('Check the new empty Vaachak Study app. Stop if any pre-existing material is visible.')
    print('Create a synthetic notebook named D08. Write a distinctive mark, save, reopen and verify.')
    print('Create one synthetic flashcard, verify its answer, then exit to Home. Keep all other apps untouched.')
    need(input('Only after those checks, type UPDATE D08: ') == 'UPDATE D08', 'No update requested')
    need(dev.inspect(first) == initial and [sha(first), sha(final)] == expected, 'Installed predecessor or payload changed')
    dev.install(final, True)
    updated = dev.inspect(final)
    need(updated == dict(initial, apk=expected[1]), 'UID, installed bytes or other Vaachak identities changed')
    record(out/'updated.json', updated)
    dev.launch()
    print('Reopen D08 and check the same mark and the saved card answer. Confirm the launcher icon and label.')
    need(input('Only if all match, type PRESERVED: ') == 'PRESERVED', 'Owner confirmation missing')
    need(dev.inspect(final) == updated, 'Final identity drift')
    record(out/'review.json', dict(before=initial, after=updated, serial=dev.serial,
                                   owner='PRESERVED', scope='D08 synthetic same-source update only'))
    print('PASS signed update and installed byte checks. Synthetic persistence confirmed by owner.')
