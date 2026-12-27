"""D08 review evidence. Never authorize publication, upload or merge."""
import json
from pathlib import Path
import re
import subprocess as sp
import sys
import tempfile
from verify import need, sha
from upgrade import record

REPO = 'vaachak-platform/vaachak-supernote'
CHECKS = {
    'Build, test, and static analysis', 'Android lint and detekt', 'Source security scan',
    'Build, test and analyze', 'Analyze', 'Analyze native Rust', 'CodeQL', 'mobsfscan',
    'Host Rust, JNI and Android API 27 library', 'Native reader, host regression and offline APK',
    'Study resolved Maven and registry notice assurance', 'Study native host coverage evidence',
    'Study independent JVM regression and Android lint',
}
DECISIONS = ['Run A two-gesture failure and Run B disposition', 'Native and persistence security review',
             'PDFium 8206 applicability and dependency review', 'License, notices and corresponding source',
             'Release build and residual performance risk', 'Owner acceptance for release review']


def read(p):
    return json.loads(p.read_bytes())


def hosted_data(tree, pr, commit, checks, status):
    head = pr['head']['sha']
    need(pr['number'] == 47 and pr['state'] == 'open' and pr['base']['ref'] == 'main'
         and pr['head']['ref'] == 'validation/study-d07-assurance' and
         pr['head']['repo']['full_name'] == REPO and pr['base']['repo']['full_name'] == REPO and
         commit['sha'] == head and commit['tree']['sha'] == tree, 'PR 47 has a different source tree')
    rows = checks['check_runs']
    contexts = status['statuses']
    need(len(rows) == checks['total_count'] and len(contexts) == status['total_count'] and
         all(r['head_sha'] == head and r['conclusion'] == 'success' and r['status'] == 'completed' for r in rows)
         and all(r['state'] == 'success' for r in contexts), 'Missing, pending or non-green hosted checks')
    names = {r['name'] for r in rows} | {r['context'] for r in contexts}
    need(CHECKS <= names, 'Missing hosted checks '+str(sorted(CHECKS-names)))
    return dict(head=head, tree=tree, names=sorted(names), draft=pr['draft'],
                runs={str(r['id']):r['name'] for r in rows})


def hosted(tree):
    def api(url):
        return json.loads(sp.check_output(['gh','api','repos/'+REPO+'/'+url], timeout=90))
    pr = api('pulls/47')
    head = pr['head']['sha']
    need(re.fullmatch('[0-9a-f]{40}', head), 'Invalid PR revision')
    data = hosted_data(tree, pr, api('git/commits/'+head), api('commits/'+head+'/check-runs?per_page=100'),
                       api('commits/'+head+'/status?per_page=100'))
    need(api('pulls/47')['head']['sha'] == head, 'PR moved during verification')
    return data


def hardware(b, approved):
    import finish
    f = finish
    owner = b.D/'r414-owner.json'
    g = read(approved/'verified-golden.json')
    need(g['review'] == sha(owner) and g['second'] == b.RECEIPT and
         g['approval'] == sha(approved/'golden/approval.json'), 'Golden receipt drift')
    f.review.validate_owner(read(owner), read(b.A/'visual-contract-r43.json'), b.A)
    f.review.replay(b.B, approved/'golden')
    p = Path(read(b.OUT/'pen-b.json')['directory'])
    r = sp.run(b.command('physical.py','check',b.B,p,b.OUT/'hardware'),cwd=b.Q,stdout=sp.PIPE,text=True)
    need(r.returncode == 2, 'R4.14 hardware records incomplete or outside limits')
    rows = r.stdout.splitlines()
    report = json.loads('\n'.join(rows[rows.index('{'):]))
    need(report['assessment'] == 'REVIEW_REQUIRED' and set(report['timings']) == set(f.physical.LIMITS)
         and all(item['within_limits'] is True for item in report['timings'].values()), 'Open timings')
    return report


def decisions(folder, expected):
    data = read(folder/'decisions.json')
    need(data['tree'] == expected['tree'] and data['signed'] == expected['signed'] and
         data['reviewer'].strip() and set(data['items']) == set(DECISIONS), 'Review not bound to signed tree')
    for name, row in data['items'].items():
        n = row['evidence']
        need(row['decision'] == 'ACCEPTED' and row['basis'].strip() and n and Path(n).name == n and
             n != 'decisions.json' and not (folder/n).is_symlink() and (folder/n).stat().st_size > 0,
             'Incomplete decision '+name)
        row['evidence_sha256'] = sha(folder/n)
    return data


def run(action, tree, b, session, rc, validate_signed):
    folder = session/'review'
    approval = b.PAIR/'approved-review'
    if action == 'status':
        for name, path in [('unsigned',session/'build.json'), ('signed',rc/'signed.json'),
                           ('upgrade',session/'upgrade/review.json'), ('owner golden',approval/'verified-golden.json'),
                           ('owner decisions',folder/'decisions.json')]:
            print(name, 'PRESENT (inventory only)' if path.is_file() else 'OPEN')
        print('Run A retained as failed. Supplemental Run B verified. Release held.')
        return
    a, c = validate_signed(tree)
    expected = dict(tree=tree, signed=sha(rc/'signed.json'))
    if action == 'review':
        folder.mkdir(exist_ok=True)
        if not (folder/'decisions.json').exists():
            record(folder/'decisions.json',dict(**expected,reviewer='',
                items={k:dict(decision='OPEN',basis='',evidence='') for k in DECISIONS}))
        print('Private decisions',folder/'decisions.json')
        print('R4.14 evidence',b.OUT/'hardware')
        print('Existing owner review',b.A/'review.html')
        print('No decisions inferred.')
        return
    u = read(session/'upgrade/review.json')
    need(u['serial'] == b.SERIAL and u['owner'] == 'PRESERVED' and u['before']['apk'] == sha(a)
         and u['after'] == dict(u['before'],apk=sha(c)) and
         u['before'] == read(session/'upgrade/initial.json') and u['after'] == read(session/'upgrade/updated.json'),
         'Wrong upgrade receipt')
    manual = decisions(folder, expected)
    remote = hosted(tree)
    report = hardware(b, approval)
    need(hosted(tree) == remote, 'Hosted results changed')
    output = Path(tempfile.mkdtemp(prefix='acceptance-',dir=session))/'review.json'
    record(output,dict(**expected, manual=manual, hosted=remote, hardware=report,
                       source=read(session/'source.json'), upgrade=u, golden=sha(approval/'verified-golden.json'),
                       disposition='READY_FOR_HUMAN_REVIEW_ONLY', publication='BLOCKED'))
    print('Review evidence',output,sha(output))
    print('No authorization to merge or publish.')
