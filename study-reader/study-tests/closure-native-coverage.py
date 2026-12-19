#!/usr/bin/env python3
"""Collect host LLVM native coverage, with test binaries from Cargo's actual build messages."""
import json
import os
import subprocess
import sys
from pathlib import Path

out = Path(sys.argv[1]).resolve()
out.mkdir(parents=True, exist_ok=True)
env = dict(os.environ, CARGO_TARGET_DIR=str(out / 'target'), RUSTFLAGS='-C instrument-coverage',
           LLVM_PROFILE_FILE=str(out / '%p-%m.profraw'))
base = ['cargo', 'test', '--locked', '--workspace']
with (out / 'cargo-build.jsonl').open('w') as stream:
    subprocess.run(base + ['--no-run', '--message-format=json'], env=env, stdout=stream, check=True)
binaries = sorted({row['executable'] for line in (out / 'cargo-build.jsonl').read_text().splitlines()
                   if (row := json.loads(line)).get('reason') == 'compiler-artifact' and
                   row.get('profile', {}).get('test') and row.get('executable')})
if not binaries:
    raise ValueError('No native test binaries')
with (out / 'tests.log').open('w') as log:
    subprocess.run(base + ['--', '--nocapture'], env=env, stdout=log, stderr=subprocess.STDOUT, check=True)
if 'host libpdfium UNVERIFIED' in (out / 'tests.log').read_text():
    raise ValueError('Unverified PDFium during coverage collection')
profiles = sorted(out.glob('*.profraw'))
if not profiles:
    raise ValueError('No native coverage profiles')
sysroot = Path(subprocess.check_output(['rustc', '--print', 'sysroot'], text=True).strip())
host = next(s.split(': ', 1)[1] for s in subprocess.check_output(['rustc', '-vV'], text=True).splitlines() if s.startswith('host: '))
tools = sysroot / 'lib' / 'rustlib' / host / 'bin'
merged = out / 'native.profdata'
subprocess.run([str(tools / 'llvm-profdata'), 'merge', '-sparse', *map(str, profiles), '-o', str(merged)], check=True)
cmd = [str(tools / 'llvm-cov'), 'export', '--summary-only', '-instr-profile=' + str(merged), binaries[0]]
for binary in binaries[1:]:
    cmd.extend(['-object', binary])
with (out / 'native-coverage.json').open('w') as stream:
    subprocess.run(cmd, stdout=stream, check=True)
report = json.loads((out / 'native-coverage.json').read_text())
root = Path.cwd().resolve()
files = {}
for group in report['data']:
    for row in group['files']:
        path = Path(row['filename']).resolve()
        if path.is_relative_to(root) and '/src/' in str(path) and path.suffix == '.rs' and not path.is_relative_to(out):
            key = str(path.relative_to(root))
            if key in files:
                raise ValueError('Duplicate native coverage file ' + key)
            files[key] = row['summary']['lines']
if not files or not any(row['covered'] for row in files.values()):
    raise ValueError('No measured project source coverage')
(out / 'native-project-coverage.json').write_text(json.dumps({'scope': 'host workspace test coverage, JNI and device-only paths not claimed', 'files': files,
    'covered': sum(x['covered'] for x in files.values()), 'lines': sum(x['count'] for x in files.values())}, indent=2) + '\n')
print('PASS: native host coverage evidence collected')
