#!/usr/bin/env python3
"""Synthetic parser checks only; never a device or JVM execution result."""
import contextlib
import importlib.util
import io
from pathlib import Path
import re
import tempfile
import unittest
import xml.etree.ElementTree as ET

HERE = Path(__file__).resolve().parent
spec = importlib.util.spec_from_file_location('r412', HERE / 'assurance-r412-coverage.py')
gate = importlib.util.module_from_spec(spec)
spec.loader.exec_module(gate)

def fixture(covered=True, missing=False):
    report = ET.Element('report')
    pkgs = {}
    source = None
    omitted = False
    for line in (HERE / 'assurance-r412-main.diff').read_text().splitlines():
        if line.startswith('+++ b/'):
            path = line[6:]
            source = None
            if path.endswith(('.java', '.kt')):
                if missing and not omitted:
                    omitted = True
                else:
                    pkgname = path.split('/src/main/java/',1)[1].rsplit('/',1)[0]
                    if pkgname not in pkgs: pkgs[pkgname] = ET.SubElement(report, 'package', name=pkgname)
                    source = ET.SubElement(pkgs[pkgname], 'sourcefile', name=Path(path).name)
        if source is not None:
            hunk = re.match(r'@@ -\d+(?:,\d+)? \+(\d+)(?:,(\d+))? @@', line)
            if hunk:
                start, count = int(hunk[1]), int(hunk[2] or 1)
                for n in range(start, start + count):
                    ET.SubElement(source, 'line', nr=str(n), ci='1' if covered else '0', mi='0' if covered else '1')
    return ET.ElementTree(report)

class Gates(unittest.TestCase):
    def run_fixture(self, row):
        with tempfile.TemporaryDirectory() as tmp:
            xml, out = Path(tmp)/'synthetic.xml', Path(tmp)/'report.json'
            row.write(xml)
            with contextlib.redirect_stdout(io.StringIO()):
                gate.qualify(xml, out)
            self.assertTrue(out.exists())

    def test_full_mapping(self):
        self.run_fixture(fixture())

    def test_missing_source(self):
        with self.assertRaisesRegex(ValueError, 'mapping missing'):
            self.run_fixture(fixture(missing=True))

    def test_low_coverage(self):
        with self.assertRaisesRegex(ValueError, 'below 80%'):
            self.run_fixture(fixture(covered=False))

if __name__ == '__main__':
    unittest.main(verbosity=2)
