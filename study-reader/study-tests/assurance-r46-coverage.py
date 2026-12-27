#!/usr/bin/env python3
"""Exact new-source gate plus surviving historical-line ledger. No coverage synthesis."""
import hashlib
import importlib.util
import json
from pathlib import Path
import sys

HERE=Path(__file__).resolve().parent
ROOT=HERE.parent.parent
def load(name):
    spec=importlib.util.spec_from_file_location(name,HERE/(name+'.py'))
    m=importlib.util.module_from_spec(spec);spec.loader.exec_module(m);return m
def require(ok,msg):
    if not ok:raise ValueError(msg)
def sha(path):return hashlib.sha256(path.read_bytes()).hexdigest()
def metadata():
    s=json.loads((HERE/'assurance-r46-source.json').read_text())
    require(sha(HERE/'assurance-r46-main.diff')==s['diff_sha256'],'R4.6 diff mismatch')
    for n,digest in s['source'].items():
        require(sha(ROOT/n)==digest,'R4.6 exact source mismatch: '+n)
    require(set(s['historical'])=={'r4','r431','r44','r442'},'Missing retained historical scope')
    require(set(s['password_lines'])=={'616','618'},'Missing password repair identity')
    home=next(n for n in s['source'] if n.endswith('/StudyHomeActivity.kt'))
    lines=(ROOT/home).read_text().splitlines()
    require('isSaveEnabled = false' in lines[s['password_lines']['616']-1] and
            'minimumHeight = targetHeight' in lines[s['password_lines']['618']-1],'Wrong remapped password repair')
    return s

def qualify(xml,output=None):
    s=metadata();metrics=load('closure-metrics');r2=load('assurance-r2-coverage')
    main=metrics.patch(xml,(HERE/'assurance-r46-main.diff').read_text(),'exact R4.5.1 production source')
    hist={}
    for name,scope in s['historical'].items():
        rows=[]
        for path,entry in scope['files'].items():
            if not entry['retained']:continue
            rows.append('+++ b/'+path)
            for n in sorted(entry['retained'].values()):rows.append(f'@@ -0,0 +{n} @@')
        report=metrics.patch(xml,'\n'.join(rows),'actual surviving prior source line identities '+name)
        report['original_diff_sha256']=scope['original_diff_sha256']
        report['replaced_or_deleted']={p:e['replaced_or_deleted'] for p,e in scope['files'].items()}
        hist[name]=report
    result={'r46_changed':main,'historical_retained':hist,'password_lines':s['password_lines']}
    if output:output.write_text(json.dumps(result,indent=2)+'\n')
    for name,report in [('R4.6',main),*hist.items()]:
        require(report['files'] and all(r['source_matched'] for r in report['files']),name+' source coverage mapping missing')
        r2.changed_floors(report)
    print('PASS: independent R4.6 new scope and all four surviving historical source scopes')
    return result

if __name__=='__main__':qualify(*map(Path,sys.argv[1:]))
