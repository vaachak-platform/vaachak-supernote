#!/usr/bin/env python3
"""Executable tests for isolated coverage evidence, including real LLVM when available."""
import importlib.util
import shutil
import subprocess
import tempfile
import unittest
from pathlib import Path

spec = importlib.util.spec_from_file_location('coverage', Path(__file__).with_name('closure-native-coverage.py'))
coverage = importlib.util.module_from_spec(spec)
spec.loader.exec_module(coverage)

class CoverageTest(unittest.TestCase):
    def test_union(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            path = root / 'crate/src/lib.rs'
            lines = coverage.collect_lcov(f'SF:{path}\nDA:1,0\nDA:2,1\nend_of_record\n', root, root/'build')
            coverage.union(lines, coverage.collect_lcov(f'SF:{path}\nDA:1,2\nDA:2,0\nDA:3,0\nend_of_record\n', root, root/'build'))
            self.assertEqual(lines, {'crate/src/lib.rs': {1:2, 2:1, 3:0}})
            self.assertEqual(coverage.collect_lcov('SF:/unrelated/src/file.rs\nDA:1,5\nend_of_record\n',root,root/'build'),{})
            with self.assertRaises(ValueError):
                coverage.collect_lcov(f'SF:{path}\nDA:1,-1\nend_of_record\n',root,root/'build')
    def test_warning_is_fatal(self):
        with tempfile.TemporaryDirectory() as tmp:
            log = Path(tmp)/'warnings.log'
            import sys
            with self.assertRaises(RuntimeError):
                coverage.checked_tool([sys.executable,'-c','import sys; print("warning: mismatched data", file=sys.stderr)'],log)
            self.assertIn('mismatched data', log.read_text())
    @unittest.skipUnless(all(shutil.which(x) for x in ('clang','llvm-cov','llvm-profdata')), 'Standalone LLVM fixture requires clang and LLVM tools')
    def test_actual_llvm(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            path = root/'crate/src/lib.rs'; path.parent.mkdir(parents=True)
            path.write_text('int main(int argc, char **argv) {\n if (argc > 1) {\n  return 0;\n }\n return 0;\n}\n')
            result = {}
            import os
            for i in range(2):
                binary=root/f'test{i}'; raw=root/f'{i}.profraw'; merged=root/f'{i}.profdata'
                subprocess.run(['clang','-x','c','-fprofile-instr-generate','-fcoverage-mapping',str(path),'-o',str(binary)],check=True)
                subprocess.run([str(binary)]+(['arg'] if i else []),env=dict(os.environ,LLVM_PROFILE_FILE=str(raw)),check=True)
                coverage.checked_tool(['llvm-profdata','merge','-sparse',str(raw),'-o',str(merged)],root/'tools.log')
                lcov=coverage.checked_tool(['llvm-cov','export','--format=lcov',f'-instr-profile={merged}',str(binary)],root/'tools.log')
                coverage.union(result,coverage.collect_lcov(lcov,root,root/'build'))
            self.assertIn('crate/src/lib.rs',result)
            self.assertGreater(result['crate/src/lib.rs'][3],0)
            self.assertGreater(result['crate/src/lib.rs'][5],0)

if __name__ == '__main__': unittest.main(verbosity=2)
