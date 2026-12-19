#!/usr/bin/env python3
"""Run exact Cargo test executables in isolation; union project LCOV lines, never merge incompatible profiles."""
import json
import os
import re
import subprocess
import sys
import tempfile
from pathlib import Path


def collect_lcov(text, root, out):
    files = {}
    path = None
    for line in text.splitlines():
        if line.startswith('SF:'):
            source = Path(line[3:]).resolve()
            path = (str(source.relative_to(root)) if source.is_relative_to(root)
                    and '/src/' in str(source) and source.suffix == '.rs'
                    and not source.is_relative_to(out) else None)
        elif line == 'end_of_record':
            path = None
        elif path and line.startswith('DA:'):
            number, count, *_ = line[3:].split(',')
            number, count = int(number), int(count)
            if number <= 0 or count < 0:
                raise ValueError('Invalid native line data')
            lines = files.setdefault(path, {})
            lines[number] = max(count, lines.get(number, 0))
    return files


def union(dest, source):
    for name, lines in source.items():
        target = dest.setdefault(name, {})
        for number, count in lines.items():
            target[number] = max(target.get(number, 0), count)


def checked_tool(cmd, logfile):
    result = subprocess.run(cmd, text=True, stdout=subprocess.PIPE, stderr=subprocess.PIPE, check=False)
    with logfile.open('a') as log:
        log.write(f'{Path(cmd[0]).name}: {result.stderr}\n')
    # Do not silently accept missing/mismatched profiles. Tool warnings are preserved and fatal.
    if result.returncode or result.stderr.strip():
        raise RuntimeError(f'Coverage tool rejected: {Path(cmd[0]).name}; see {logfile}')
    return result.stdout


def main(out):
    out = out.resolve()
    out.mkdir(parents=True, exist_ok=True)
    root = Path.cwd().resolve()
    env = dict(os.environ, CARGO_TARGET_DIR=str(out / 'target'), RUSTFLAGS='-C instrument-coverage')
    base = ['cargo', 'test', '--locked', '--workspace']
    metadata = json.loads(subprocess.check_output(['cargo', 'metadata', '--locked', '--format-version', '1'], env=env))
    packages = {p['id']: Path(p['manifest_path']).parent for p in metadata['packages']}
    with (out / 'cargo-build.jsonl').open('w') as stream:
        subprocess.run(base + ['--no-run', '--message-format=json'], env=env, stdout=stream, check=True)
    binaries = {}
    for line in (out / 'cargo-build.jsonl').read_text().splitlines():
        row = json.loads(line)
        if row.get('reason') == 'compiler-artifact' and row.get('profile', {}).get('test') and row.get('executable'):
            executable = Path(row['executable']).resolve(strict=True)
            if not executable.is_relative_to(out / 'target') or row['package_id'] not in packages:
                raise ValueError('Unexpected test binary')
            binaries[executable] = packages[row['package_id']]
    if not binaries:
        raise ValueError('No native test binaries')
    sysroot = Path(subprocess.check_output(['rustc', '--print', 'sysroot'], text=True).strip())
    host = next(s.split(': ', 1)[1] for s in subprocess.check_output(['rustc', '-vV'], text=True).splitlines() if s.startswith('host: '))
    tools = sysroot / 'lib' / 'rustlib' / host / 'bin'
    profile_tool, cov_tool = str(tools / 'llvm-profdata'), str(tools / 'llvm-cov')
    env['LD_LIBRARY_PATH'] = os.pathsep.join([str(out / 'target/debug/deps'), str(out / 'target/debug'),
        str(sysroot / 'lib'), env.get('LD_LIBRARY_PATH', '')]).rstrip(os.pathsep)
    coverage = {}
    reports = []
    tool_log = out / 'coverage-tools.log'
    tool_log.write_text('')
    with (out / 'tests.log').open('w') as log:
        for index, (binary, cwd) in enumerate(sorted(binaries.items())):
            log.write(f'\n=== {binary.name} ===\n'); log.flush()
            with tempfile.TemporaryDirectory(prefix='isolated-', dir=out) as temp:
                tmp = Path(temp)
                run_env = dict(env, LLVM_PROFILE_FILE=str(tmp / '%p-%m.profraw'), CARGO_MANIFEST_DIR=str(cwd))
                subprocess.run([str(binary), '--nocapture'], cwd=cwd, env=run_env, stdout=log, stderr=subprocess.STDOUT, check=True)
                profiles = sorted(tmp.glob('*.profraw'))
                if not profiles:
                    raise ValueError(f'No profiles from {binary.name}')
                merged = tmp / 'native.profdata'
                checked_tool([profile_tool, 'merge', '-sparse', *map(str, profiles), '-o', str(merged)], tool_log)
                lcov = checked_tool([cov_tool, 'export', '--format=lcov', '-instr-profile=' + str(merged), str(binary)], tool_log)
                lines = collect_lcov(lcov, root, out)
                union(coverage, lines)
                reports.append({'binary': binary.name, 'project_files': len(lines), 'profiles': len(profiles)})
                (out / f'lines-{index:02d}.json').write_text(json.dumps(lines, sort_keys=True))
        # Preserve doc-test execution independently; its profile is not mixed with test executables.
        with tempfile.TemporaryDirectory(prefix='doctest-', dir=out) as temp:
            subprocess.run(base + ['--doc', '--', '--nocapture'], env=dict(env, LLVM_PROFILE_FILE=str(Path(temp) / '%p-%m.profraw')), stdout=log, stderr=subprocess.STDOUT, check=True)
    tests = (out / 'tests.log').read_text()
    if 'host libpdfium UNVERIFIED' in tests:
        raise ValueError('Unverified PDFium during coverage collection')
    counts = re.findall(r'test result: (?:ok|FAILED)\. (\d+) passed; (\d+) failed; (\d+) ignored;', tests)
    if not counts or sum(int(r[0]) for r in counts) < 1085 or sum(int(r[1]) for r in counts) or sum(int(r[2]) for r in counts) > 5:
        raise ValueError('Native coverage test count regression')
    files = {name: {'count': len(lines), 'covered': sum(n > 0 for n in lines.values())} for name, lines in sorted(coverage.items())}
    if not files or not any(row['covered'] for row in files.values()):
        raise ValueError('No measured project source coverage')
    report = {'scope': 'host test executable line union, includes test code; JNI and device-only paths not claimed',
              'method': 'isolated executable profiles; max execution count per source line; warnings fatal',
              'binaries': reports, 'files': files, 'covered': sum(x['covered'] for x in files.values()),
              'lines': sum(x['count'] for x in files.values())}
    (out / 'native-project-coverage.json').write_text(json.dumps(report, indent=2) + '\n')
    print('PASS: native host coverage evidence collected')


if __name__ == '__main__':
    main(Path(sys.argv[1]))
