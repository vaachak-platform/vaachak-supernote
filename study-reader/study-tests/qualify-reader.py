#!/usr/bin/env python3
"""D07 reader-only coverage and locked Rust dependency evidence; no silent exclusions."""
import argparse
import datetime
import json
import re
import tomllib
import urllib.request
import urllib.error
import time
import xml.etree.ElementTree as ET
from pathlib import Path

REGISTRY = 'registry+https://github.com/rust-lang/crates.io-index'
ALLOW = set('MIT Apache-2.0 BSD-3-Clause BSD-2-Clause ISC Zlib Unicode-3.0 Unicode-DFS-2016 CC0-1.0 0BSD AGPL-3.0-only AGPL-3.0 MPL-2.0'.split()) | {'Apache-2.0 WITH LLVM-exception'}


def require(condition, message):
    if not condition:
        raise ValueError(message)


def license_ok(expression):
    # Cargo's old slash spelling means OR; AND requires every term, not just one.
    normalized = expression.replace('/', ' OR ')
    tokens = re.findall(r'\(|\)|[A-Za-z0-9.+-]+(?: WITH [A-Za-z0-9.+-]+)?', normalized)
    require(''.join(tokens).replace(' ', '') == re.sub(r'\s+', '', normalized), 'Invalid SPDX token')
    cursor = 0

    def term():
        nonlocal cursor
        require(cursor < len(tokens), 'Incomplete license expression')
        token = tokens[cursor]
        cursor += 1
        if token == '(':
            value = disjunction()
            require(cursor < len(tokens) and tokens[cursor] == ')', 'Unclosed license expression')
            cursor += 1
            return value
        require(token not in (')', 'AND', 'OR'), 'Invalid license atom')
        return token in ALLOW

    def conjunction():
        nonlocal cursor
        value = term()
        while cursor < len(tokens) and tokens[cursor] == 'AND':
            cursor += 1
            next_value = term()
            value = value and next_value
        return value

    def disjunction():
        nonlocal cursor
        value = conjunction()
        while cursor < len(tokens) and tokens[cursor] == 'OR':
            cursor += 1
            next_value = conjunction()
            value = value or next_value
        return value

    result = disjunction()
    require(cursor == len(tokens), 'Unexpected license token')
    return result


def coverage(path):
    root = ET.parse(path).getroot()
    require(root.tag == 'report', 'Not a Kover report')
    def line_count(node):
        counters = [c for c in node.findall('counter') if c.get('type') == 'LINE']
        require(len(counters) == 1, 'Missing or duplicate LINE counters')
        c = counters[0]
        covered, missed = int(c.attrib['covered']), int(c.attrib['missed'])
        require(covered >= 0 and missed >= 0 and covered + missed > 0, 'Invalid line counts')
        return {'covered': covered, 'missed': missed, 'percent': round(100 * covered / (covered + missed), 4)}
    packages = {}
    for package in root.findall('package'):
        name = package.attrib['name']
        require(name not in packages, 'Duplicate package')
        packages[name] = line_count(package)
    whole = line_count(root)
    require(sum(p['covered'] for p in packages.values()) == whole['covered'], 'Coverage package sum mismatch')
    require(sum(p['missed'] for p in packages.values()) == whole['missed'], 'Coverage package sum mismatch')
    vault = packages['org/vaachak/study/core/vault']
    # D06 measured floors, not a fabricated 80% whole-reader claim. Keep the measured D06 vault ratio and
    # prevent loss of executed line count; report whole-reader and all packages unfiltered.
    require(whole['covered'] >= 2723, 'Reader covered-line count below qualified D06')
    require(vault['covered'] >= 1769 and vault['covered'] * 1846 >= 1769 * (vault['covered'] + vault['missed']), 'Learning vault coverage regression')
    return {'whole_reader': whole, 'packages': packages, 'minimums': {'reader_covered_lines': 2723, 'vault_covered_lines': 1769, 'vault_percent': 95.8288}}


def inventory(lock, metadata, allow_missing=False):
    packages = tomllib.loads(Path(lock).read_text())['package']
    external = {(p['name'], p['version']): p for p in packages if p.get('source')}
    require(external, 'No locked registry dependencies')
    for p in external.values():
        require(p['source'] == REGISTRY and re.fullmatch('[0-9a-f]{64}', p.get('checksum', '')), 'Unverified locked source')
    resolved = {(p['name'], p['version']): p for p in json.loads(Path(metadata).read_text())['packages'] if p.get('source')}
    require(resolved.keys() <= external.keys(), 'Metadata contains unlocked registry packages')
    missing = sorted(external.keys() - resolved.keys())
    require(allow_missing or not missing, f'Lock/metadata inventory mismatch: {missing}')
    result = []
    for key in sorted(resolved):
        p = external[key]
        m = resolved[key]
        require(m['source'] == REGISTRY and bool(m.get('license')) and license_ok(m['license']), f'License or registry review required: {key} {m.get("license")}')
        result.append({'name': key[0], 'version': key[1], 'checksum': p['checksum'], 'license': m['license']})
    return result, missing


def query_osv(queries):
    request = urllib.request.Request('https://api.osv.dev/v1/querybatch', data=json.dumps({'queries': queries}).encode(), headers={'Content-Type': 'application/json', 'User-Agent': 'VaachakStudyQualification'})
    for attempt in range(3):
        try:
            with urllib.request.urlopen(request, timeout=45) as response:
                data = response.read(8 * 1024 * 1024 + 1)
            require(len(data) <= 8 * 1024 * 1024, 'OSV response limit')
            return json.loads(data)
        except (urllib.error.URLError, TimeoutError) as exc:
            if attempt == 2 or (isinstance(exc, urllib.error.HTTPError) and exc.code not in (429, 500, 502, 503, 504)):
                raise
            time.sleep(2 ** (attempt + 1))


def scan(packages, query=query_osv):
    findings = []
    for offset in range(0, len(packages), 50):
        batch = packages[offset:offset+50]
        pending = [(p, {'package': {'ecosystem': 'crates.io', 'name': p['name']}, 'version': p['version']}) for p in batch]
        for _ in range(20):
            if not pending:
                break
            results = query([q for _, q in pending])['results']
            require(isinstance(results, list) and len(results) == len(pending), 'Incomplete OSV response')
            following = []
            for (p, q), response in zip(pending, results):
                require(isinstance(response, dict) and set(response) <= {'vulns', 'next_page_token'}, 'Unknown OSV result')
                vulns = response.get('vulns', [])
                require(isinstance(vulns, list), 'Invalid advisory list')
                for vuln in vulns:
                    require(isinstance(vuln.get('id'), str) and vuln['id'], 'Invalid advisory ID')
                    findings.append({'name': p['name'], 'version': p['version'], 'id': vuln['id']})
                token = response.get('next_page_token')
                if token:
                    require(isinstance(token, str) and token != q.get('page_token'), 'Repeated or invalid OSV page token')
                    following.append((p, {**q, 'page_token': token}))
            pending = following
        require(not pending, 'OSV pagination limit reached')
    return findings


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument('coverage_xml', type=Path)
    parser.add_argument('cargo_lock', type=Path)
    parser.add_argument('cargo_metadata', type=Path)
    parser.add_argument('output', type=Path)
    parser.add_argument('--inventory-only', action='store_true', help='Offline analysis, explicitly not a vulnerability qualification')
    args = parser.parse_args()
    report = {'timestamp_utc': datetime.datetime.now(datetime.timezone.utc).isoformat(), 'status': 'incomplete'}
    errors = []
    try:
        report['coverage'] = coverage(args.coverage_xml)
    except Exception as exc:
        errors.append(f'coverage: {exc}')
    try:
        report['rust_registry_inventory'], report['missing_registry_metadata'] = inventory(args.cargo_lock, args.cargo_metadata, args.inventory_only)
        if not args.inventory_only:
            report['osv_findings'] = scan(report['rust_registry_inventory'])
            require(not report['osv_findings'], 'Registry vulnerability findings require review; no automatic suppression')
    except Exception as exc:
        errors.append(f'dependency assurance: {exc}')
    if errors:
        report['errors'] = errors
        report['status'] = 'fail'
    elif args.inventory_only:
        report['status'] = 'inventory-only; live vulnerability query NOT executed'
    else:
        report['status'] = 'pass'
    args.output.write_text(json.dumps(report, indent=2) + '\n')
    require(not errors, '; '.join(errors))
    print(f"Reader coverage and {len(report['rust_registry_inventory'])} registry metadata entries: {report['status']}")


if __name__ == '__main__':
    main()
