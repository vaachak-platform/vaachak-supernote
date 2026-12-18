#!/usr/bin/env python3
"""Fail closed on new MobSF findings without suppressing the original SARIF."""
import collections
import json
import pathlib
import sys
from urllib.parse import unquote, urlsplit


def inventory(report):
    if report.get('version') != '2.1.0' or not report.get('runs'):
        raise ValueError('Missing SARIF runs')
    counter = collections.Counter()
    for run in report['runs']:
        if run['tool']['driver']['name'] != 'mobsfscan':
            raise ValueError('Wrong scanner')
        if not run.get('invocations') or any(i.get('executionSuccessful') is not True for i in run['invocations']):
            raise ValueError('Scanner invocation unsuccessful or missing')
        rules = {r['id']: r for r in run['tool']['driver']['rules']}
        for result in run['results']:
            rule = result['ruleId']
            level = result.get('level', rules[rule].get('defaultConfiguration', {}).get('level', 'warning'))
            if level not in ('warning', 'note'):
                raise ValueError(f'Blocking or unknown severity: {rule} / {level}')
            locations = result['locations']
            if len(locations) != 1:
                raise ValueError('Unexpected SARIF location count')
            loc = locations[0]['physicalLocation']
            uri = loc['artifactLocation']['uri']
            path = unquote(urlsplit(uri).path)
            if path.startswith('/'):
                prefix = '/vaachak-supernote/vaachak-supernote/'
                if prefix not in path:
                    raise ValueError('Unknown source root')
                path = path.split(prefix, 1)[1]
            if not path or '..' in pathlib.PurePosixPath(path).parts:
                raise ValueError('Invalid source path')
            snippet = loc['region']['snippet']['text']
            counter[(rule, level, path, snippet)] += 1
    return counter


def check(report, baseline):
    limits = collections.Counter({tuple(row['key']): row['count'] for row in baseline['accepted']})
    counts = inventory(report)
    excess = counts - limits
    if excess:
        for key, count in sorted(excess.items()):
            print('NEW:', count, *key, file=sys.stderr)
        raise ValueError('New or increased MobSF findings; review required')
    print(f'PASS: actual MobSF SARIF; {sum(counts.values())} findings within reviewed D03 inventory, no errors')


if __name__ == '__main__':
    base = pathlib.Path(__file__).with_name('study-mobsf-d03-reviewed.json')
    check(json.loads(pathlib.Path(sys.argv[1]).read_text()), json.loads(base.read_text()))
