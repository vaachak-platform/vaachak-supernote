#!/usr/bin/env python3
import importlib.util
import json
import tempfile
import unittest
from pathlib import Path
spec = importlib.util.spec_from_file_location('closure', Path(__file__).with_name('closure-assurance.py'))
c = importlib.util.module_from_spec(spec)
spec.loader.exec_module(c)

class AssuranceTest(unittest.TestCase):
    def fixture(self):
        return {name: {'modules': [{'name': 'org.example:one', 'version': '1.2'}], 'artifacts': [{'name': 'org.example:one', 'version': '1.2', 'file': 'one.jar', 'sha256': 'a'*64}]} for name in c.CONFIGS}
    def test_inventory_and_query_ecosystem(self):
        rows = c.maven_inventory(self.fixture())
        self.assertEqual(len(rows), 1)
        def fake(queries):
            self.assertEqual(queries[0]['package']['ecosystem'], 'Maven')
            return {'results': [{'vulns': [{'id': 'TEST-1'}]}]}
        self.assertEqual(c.maven_scan(rows, fake)[0]['id'], 'TEST-1')
    def test_missing_or_unmatched_inventory_fails(self):
        data = self.fixture(); data.pop('debugRuntimeClasspath')
        with self.assertRaises(ValueError): c.maven_inventory(data)
        data = self.fixture(); data['releaseRuntimeClasspath']['artifacts'][0]['version'] = '2.0'
        with self.assertRaises(ValueError): c.maven_inventory(data)
        data = self.fixture(); data['releaseRuntimeClasspath']['artifacts'][0]['sha256'] = 'bad'
        with self.assertRaises(ValueError): c.maven_inventory(data)
    def test_incomplete_advisory_fails(self):
        with self.assertRaises(ValueError): c.maven_scan(c.maven_inventory(self.fixture()), lambda _: {'results': []})
    def test_notice_evidence_and_missing_notice_flag(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp); package = root / 'one-1.0'; package.mkdir()
            manifest = package / 'Cargo.toml'; manifest.write_text('[package]\nname="one"\nversion="1.0"\n')
            lock = root / 'Cargo.lock'; md = root / 'metadata.json'; archive = root / 'notices.zip'
            lock.write_text(f'[[package]]\nname="one"\nversion="1.0"\nsource="{c.q.REGISTRY}"\nchecksum="{"a"*64}"\n')
            md.write_text(json.dumps({'packages': [{'name': 'one', 'version': '1.0', 'source': c.q.REGISTRY, 'license': 'MIT', 'manifest_path': str(manifest)}]}))
            self.assertTrue(c.notices(lock, md, archive)[0]['needs_notice_review'])
            (package / 'LICENSE').write_text('fixture notice')
            self.assertFalse(c.notices(lock, md, archive)[0]['needs_notice_review'])

if __name__ == '__main__': unittest.main(verbosity=2)
