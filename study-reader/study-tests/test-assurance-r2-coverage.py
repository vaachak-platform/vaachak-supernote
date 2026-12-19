#!/usr/bin/env python3
"""Boundary and failure-path regression tests for R2 evidence gates."""
import importlib.util
import unittest
from pathlib import Path

spec = importlib.util.spec_from_file_location('r2', Path(__file__).with_name('assurance-r2-coverage.py'))
r2 = importlib.util.module_from_spec(spec)
spec.loader.exec_module(r2)

class Gates(unittest.TestCase):
    def jvm(self, c=2891, m=5652, vc=1777, vm=77):
        return {'whole_reader': {'covered': c, 'missed': m},
                'packages': {'org/vaachak/study/core/vault': {'covered': vc, 'missed': vm}}}

    def native(self, c=26179, n=27699):
        return {'covered': c, 'lines': n, 'files': {'sample.rs': {'covered': c, 'count': n}}}

    def patch(self, c=4, m=1, matched=True):
        return {'covered': c, 'missed': m, 'files': [{'source_matched': matched,
                'covered': list(range(c)), 'missed': list(range(c, c+m))}]}

    def test_exact_baseline(self):
        r2.jvm_floors(self.jvm())
        r2.native_floors(self.native())

    def test_reader_floor(self):
        for report in [self.jvm(c=2890, m=5600), self.jvm(m=5653), self.jvm(m=-1)]:
            with self.assertRaises(ValueError):
                r2.jvm_floors(report)

    def test_vault_floor(self):
        for report in [self.jvm(vc=1776, vm=70), self.jvm(vm=78)]:
            with self.assertRaises(ValueError):
                r2.jvm_floors(report)

    def test_native_floor(self):
        for report in [self.native(c=26178), self.native(n=27700), self.native(c=28000)]:
            with self.assertRaises(ValueError):
                r2.native_floors(report)
        report = self.native()
        report['files']['sample.rs']['count'] -= 1
        with self.assertRaises(ValueError):
            r2.native_floors(report)

    def test_patch_floor(self):
        r2.changed_floors(self.patch())
        for report in [self.patch(c=3), self.patch(c=0,m=0), self.patch(matched=False)]:
            with self.assertRaises(ValueError):
                r2.changed_floors(report)
        report = self.patch()
        report['covered'] += 1
        with self.assertRaises(ValueError):
            r2.changed_floors(report)

if __name__ == '__main__':
    unittest.main(verbosity=2)
