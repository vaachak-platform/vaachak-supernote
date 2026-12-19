#!/usr/bin/env python3
"""Measure independent PDFium process starts and same-page repeat renders; never claim device cache."""
import hashlib
import json
from pathlib import Path
import statistics
import subprocess
import sys
import tempfile
import time


def require(value, message):
    if not value:
        raise ValueError(message)


def identity(report):
    require(len(report['documents']) == 1, 'Expected independent document process')
    row = report['documents'][0]
    require(row['samples'] and report['render_count'] == 3 * len(row['samples']), 'Missing render samples')
    require([s['page'] for s in row['samples']] == sorted({0, row['pages']//2, row['pages']-1}),
            'Missing page sample')
    for sample in row['samples']:
        require(len(sample['render_us']) == 3 and all(type(t) is int and t >= 0 for t in sample['render_us']),
                'Invalid repeat timing')
    return (report['library_sha256'], report['archive_sha256'], row['sha256'], row['bytes'], row['pages'],
            [(s['page'], s['glyphs'], s['render_sha256']) for s in row['samples']])


def measure(library, archive, documents):
    require(0 < len(documents) <= 16, 'Corpus size limit')
    script = Path(__file__).with_name('assurance-render-corpus.py')
    results, seen = [], set()
    with tempfile.TemporaryDirectory(prefix='study-r2-render-') as directory:
        for document in documents:
            require(document.stat().st_size <= 64 * 1024 * 1024, 'Document too big')
            with document.open('rb') as stream:
                before = hashlib.file_digest(stream, 'sha256').hexdigest()
            require(before not in seen, 'Duplicate corpus content')
            seen.add(before)
            measures = []
            for run in range(2):
                output = Path(directory) / f'run-{run}.json'
                output.unlink(missing_ok=True)
                start = time.perf_counter_ns()
                subprocess.run([sys.executable, str(script), str(library), str(archive), str(output), str(document)],
                               check=True, timeout=120)
                elapsed = (time.perf_counter_ns() - start) // 1000
                report = json.loads(output.read_text())
                require(identity(report)[2] == before, 'Unexpected document identity')
                measures.append({'process_elapsed_us': elapsed, 'report': report})
            require(identity(measures[0]['report']) == identity(measures[1]['report']),
                    'Independent-process rendering changed')
            results.append({'document': document.name, 'sha256': before, 'runs': measures,
                            'median_first_render_us': statistics.median(
                                s['render_us'][0] for m in measures for s in m['report']['documents'][0]['samples']),
                            'median_repeat_render_us': statistics.median(
                                t for m in measures for s in m['report']['documents'][0]['samples'] for t in s['render_us'][1:]),
                            'peak_process_rss_kib_linux': max(m['report']['peak_process_rss_kib_linux'] for m in measures)})
    return {'scope': 'fresh Linux processes (OS page cache not flushed); direct PDFium only; no Android/startup/cache SLO',
            'documents': results, 'processes': 2 * len(results),
            'render_count': sum(m['report']['render_count'] for row in results for m in row['runs'])}


if __name__ == '__main__':
    library, archive, output, *docs = map(Path, sys.argv[1:])
    report = measure(library, archive, docs)
    output.write_text(json.dumps(report, indent=2) + '\n')
    print('PASS: R2 independent-process PDFium render evidence:', report['render_count'], 'renders')
