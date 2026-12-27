#!/usr/bin/env python3
import importlib.util
from pathlib import Path
import unittest

def load(name):
    spec = importlib.util.spec_from_file_location(name,Path(__file__).with_name(name+'.py'))
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    return module

lines=load('assurance-r3-lines')
r3=load('assurance-r3-coverage')

class Tests(unittest.TestCase):
    def test_mapping(self):
        self.assertEqual(lines.remap([1,2,3,4,5,6,7,8,9],
            "@@ -2,0 +3,2 @@\n@@ -5,2 +7,1 @@\n@@ -8,1 +8,0 @@"),
            {1:1,2:2,3:5,4:6,5:None,6:None,7:8,8:None,9:9})
    def test_identity(self):
        self.assertEqual(lines.remap([1,44],""),{1:1,44:44})
        self.assertEqual(lines.remap([1,2,3], "@@ -0,0 +1,2 @@"),{1:3,2:4,3:5})
    def test_floor(self):
        report={'whole_reader':{'covered':2909,'missed':5641},
             'packages':{'org/vaachak/study/core/vault':{'covered':1777,'missed':77}}}
        r3.floors(report)
        report['whole_reader']['missed']+=1
        with self.assertRaises(ValueError): r3.floors(report)
        report['whole_reader']={'covered':2908,'missed':5500}
        with self.assertRaises(ValueError): r3.floors(report)

if __name__=='__main__': unittest.main(verbosity=2)
