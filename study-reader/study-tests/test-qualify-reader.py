#!/usr/bin/env python3
"""Offline negative tests for the CI qualification parser and advisory adapter."""
import importlib.util
import json
import tempfile
import unittest
from pathlib import Path

spec = importlib.util.spec_from_file_location('qualify_reader', Path(__file__).with_name('qualify-reader.py'))
q = importlib.util.module_from_spec(spec)
spec.loader.exec_module(q)


class QualificationTest(unittest.TestCase):
    def test_spdx_and_or_precedence(self):
        self.assertTrue(q.license_ok('(MIT OR GPL-3.0-only) AND BSD-3-Clause'))
        self.assertFalse(q.license_ok('MIT AND GPL-3.0-only'))
        self.assertTrue(q.license_ok('MIT/Apache-2.0'))
        self.assertTrue(q.license_ok('Apache-2.0 WITH LLVM-exception OR MIT'))
        self.assertFalse(q.license_ok('Apache-2.0 WITH Unknown-exception'))
        with self.assertRaises(ValueError):
            q.license_ok('MIT OR (Apache-2.0')

    def test_complete_inventory_and_missing_metadata(self):
        with tempfile.TemporaryDirectory() as tmp:
            lock = Path(tmp) / 'Cargo.lock'; md = Path(tmp) / 'metadata.json'
            lock.write_text(f'[[package]]\nname="one"\nversion="1.0"\nsource="{q.REGISTRY}"\nchecksum="{"a"*64}"\n')
            md.write_text(json.dumps({'packages': [{'name': 'one', 'version': '1.0', 'source': q.REGISTRY, 'license': 'MIT'}]}))
            rows, missing = q.inventory(lock, md)
            self.assertEqual(len(rows), 1)
            self.assertEqual(missing, [])
            md.write_text('{"packages": []}')
            with self.assertRaises(ValueError):
                q.inventory(lock, md)
            self.assertEqual(q.inventory(lock, md, True)[1], [('one', '1.0')])

    def test_coverage_missing_and_regression_rejected(self):
        with tempfile.TemporaryDirectory() as tmp:
            p = Path(tmp) / 'report.xml'
            p.write_text('<report><counter type="LINE" covered="0" missed="1"/></report>')
            with self.assertRaises(ValueError):
                q.coverage(p)
            p.write_text('<report><package name="org/vaachak/study/core/vault"><counter type="LINE" covered="1" missed="9"/></package><counter type="LINE" covered="1" missed="9"/></report>')
            with self.assertRaises(ValueError):
                q.coverage(p)

    def test_advisory_query_preserves_order_and_pagination(self):
        packages = [{'name': 'one', 'version': '1'}, {'name': 'two', 'version': '2'}]
        def fake(queries):
            if 'page_token' in queries[0]:
                self.assertEqual(queries[0]['package']['name'], 'two')
                return {'results': [{'vulns': [{'id': 'TEST-2'}]}]}
            self.assertEqual(len(queries), 2)
            return {'results': [{}, {'vulns': [{'id': 'TEST-1'}], 'next_page_token': 'next'}]}
        self.assertEqual(q.scan(packages, fake), [{'name': 'two', 'version': '2', 'id': 'TEST-1'}, {'name': 'two', 'version': '2', 'id': 'TEST-2'}])

    def test_incomplete_advisory_response_fails_closed(self):
        with self.assertRaises(ValueError):
            q.scan([{'name': 'one', 'version': '1'}], lambda _: {'results': []})
        with self.assertRaises(ValueError):
            q.scan([{'name': 'one', 'version': '1'}], lambda _: {'results': [{'error': 'test'}]})


if __name__ == '__main__':
    unittest.main(verbosity=2)
