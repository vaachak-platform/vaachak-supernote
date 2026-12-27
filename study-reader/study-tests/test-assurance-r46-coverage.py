#!/usr/bin/env python3
"""Synthetic coverage XML tests exercise actual source-bound R4.6 parser."""
import importlib.util
import re
from pathlib import Path
import tempfile
import unittest
import xml.etree.ElementTree as ET
HERE=Path(__file__).resolve().parent
spec=importlib.util.spec_from_file_location('gate',HERE/'assurance-r46-coverage.py')
gate=importlib.util.module_from_spec(spec);spec.loader.exec_module(gate)

class Gates(unittest.TestCase):
    def fixture(self,root,hit=True,omit=False):
        s=gate.metadata();m={}
        path=None
        for line in (HERE/'assurance-r46-main.diff').read_text().splitlines():
            if line.startswith('+++ b/'):path=line[6:] if line.endswith(('.kt','.java')) else None
            elif path:
                h=re.match(r'@@ -\d+(?:,\d+)? \+(\d+)(?:,(\d+))? @@',line)
                if h:m.setdefault(path,set()).update(range(int(h[1]),int(h[1])+int(h[2] or 1)))
        for entry in s['historical'].values():
            for p,rows in entry['files'].items():m.setdefault(p,set()).update(rows['retained'].values())
        report=ET.Element('report');pkg=ET.SubElement(report,'package',name='dev/jraghavan/inkread')
        for p,numbers in sorted(m.items()):
            if omit and p.endswith('/StudyR46Layout.java'):continue
            f=ET.SubElement(pkg,'sourcefile',name=Path(p).name)
            for n in sorted(numbers):ET.SubElement(f,'line',nr=str(n),ci='1' if hit else '0',mi='0' if hit else '1')
        dest=root/'test.xml';ET.ElementTree(report).write(dest);return dest
    def test_complete_scope(self):
        with tempfile.TemporaryDirectory() as t:
            p=Path(t);r=gate.qualify(self.fixture(p),p/'report.json')
            self.assertEqual(set(r['historical_retained']),{'r4','r431','r44','r442'})
            self.assertTrue(r['r46_changed']['covered'])
    def test_missing_new_source(self):
        with tempfile.TemporaryDirectory() as t:
            with self.assertRaisesRegex(ValueError,'mapping missing'):gate.qualify(self.fixture(Path(t),omit=True))
    def test_no_coverage(self):
        with tempfile.TemporaryDirectory() as t:
            with self.assertRaisesRegex(ValueError,'below 80%'):gate.qualify(self.fixture(Path(t),hit=False))
if __name__=='__main__':unittest.main(verbosity=2)
