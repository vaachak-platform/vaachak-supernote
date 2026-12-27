#!/usr/bin/env python3
"""Execute the actual runner state machine against explicit synthetic transport fixtures."""
import contextlib
import gzip
import importlib.util
from unittest.mock import patch as patch_environment
import io
from pathlib import Path
import tempfile
import unittest
from unittest.mock import patch

HERE=Path(__file__).resolve().parent
spec=importlib.util.spec_from_file_location("runner",HERE/"run-visual-scenarios.py")
r=importlib.util.module_from_spec(spec);spec.loader.exec_module(r)
v=r.v

def success(name):
    cls,method=name.split("#")
    prefix=f"INSTRUMENTATION_STATUS: class={cls}\nINSTRUMENTATION_STATUS: test={method}\n"
    return prefix+"INSTRUMENTATION_STATUS_CODE: 1\n"+prefix+"INSTRUMENTATION_STATUS_CODE: 0\nOK (1 test)\nINSTRUMENTATION_CODE: -1\n"

@patch_environment.dict("os.environ", VAACHAK_STUDY_SERIAL="SNTEST00000001")
class Tests(unittest.TestCase):
    def test_real_historical_failures(self):
        c=v.load(v.CONTRACT)
        empty=gzip.decompress((HERE/"fixtures/r4421-empty.instrumentation.log.gz").read_bytes()).decode()
        workflows=gzip.decompress((HERE/"fixtures/r4421-workflow.instrumentation.log.gz").read_bytes()).decode()
        rows,errors=v.instrumentation_results(empty,c["expected_tests"]["empty"])
        self.assertTrue(errors);self.assertEqual(["FAIL"],[row["status"] for row in rows.values()])
        rows,errors=v.instrumentation_results(workflows,c["expected_tests"]["workflow"])
        self.assertTrue(errors);self.assertEqual(5,sum(x["status"]=="PASS" for x in rows.values()))
        self.assertEqual(10,sum(x["status"]=="FAIL" for x in rows.values()))
    def run_case(self,kind):
        c=v.load(v.CONTRACT)
        expected=[n for names in c["expected_tests"].values() for n in names]
        calls=[]
        with tempfile.TemporaryDirectory() as tmp:
            e=Path(tmp);(e/"captures").mkdir()
            def execute(name):
                calls.append(name)
                if kind=="real-failure":return 0,gzip.decompress((HERE/"fixtures/r4421-empty.instrumentation.log.gz").read_bytes()).decode()
                if kind=="transport":return 124,"timeout"
                return 0,success(name)
            def collect():
                if kind in ("real-failure","transport","incomplete"):return
                frames=([f for f in c["frames"] if f.startswith(("empty-","preflight-"))]
                        if len(calls)==1 else c["frames"])
                for frame in frames:
                    for ext in (".png",".json"):
                        (e/"captures"/(frame+ext)).write_text(frame)
            def frame(path,name,contract):
                if kind=="bad-frame":raise ValueError("Bad raster")
                return {"png_sha256":v.sha(path/(name+".png")),"metadata_sha256":v.sha(path/(name+".json")),"rgb_sha256":name}
            with patch.object(v,"check_frame",side_effect=frame),contextlib.redirect_stdout(io.StringIO()):
                status=r.run_cases(c,e,execute,collect)
            report=v.load(e/"scenario-run.json")
            self.assertEqual(report["passed"],status==0)
            if kind=="success":
                self.assertEqual(0,status);self.assertEqual(expected,calls);self.assertEqual(expected,report["completed"])
            else:
                self.assertEqual(1,status);self.assertEqual(expected[:1],calls);self.assertEqual([],report["completed"])
    def test_success(self):self.run_case("success")
    def test_real_failure_stops(self):self.run_case("real-failure")
    def test_transport_stops(self):self.run_case("transport")
    def test_bad_frame_stops(self):self.run_case("bad-frame")
    def test_incomplete_preflight_stops(self):self.run_case("incomplete")
    def test_run_identity(self):
        base=v.load(v.CONTRACT)["physical_package"]
        self.assertEqual(base+".runabcdef012345",v.package_for_run(base,"runabcdef012345"))
        for bad in ("run1","production","runabcdef01234g","runabcdef012345.test"):
            with self.assertRaises(ValueError):v.package_for_run(base,bad)

if __name__=="__main__":unittest.main(verbosity=2)
