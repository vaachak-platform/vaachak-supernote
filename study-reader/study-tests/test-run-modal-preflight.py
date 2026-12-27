"""Execute the real preflight state machine with synthetic transport and verifier fixtures."""
import contextlib
import importlib.util
from unittest.mock import patch as patch_environment
import io
from pathlib import Path
import tempfile
import unittest
from unittest.mock import patch

spec=importlib.util.spec_from_file_location("runner",Path(__file__).with_name("run-modal-preflight.py"))
r=importlib.util.module_from_spec(spec);spec.loader.exec_module(r)
v=r.v

def success(name):
    cls,method=name.split("#")
    prefix=f"INSTRUMENTATION_STATUS: class={cls}\nINSTRUMENTATION_STATUS: test={method}\n"
    return prefix+"INSTRUMENTATION_STATUS_CODE: 1\n"+prefix+"INSTRUMENTATION_STATUS_CODE: 0\nOK (1 test)\nINSTRUMENTATION_CODE: -1\n"

@patch_environment.dict("os.environ", VAACHAK_STUDY_SERIAL="SNTEST00000001")
class Tests(unittest.TestCase):
    def exercise(self,kind):
        c=v.load(v.CONTRACT)
        app=v.package_for_run(c["physical_package"],"run123456abcdef")
        with tempfile.TemporaryDirectory() as tmp:
            d=Path(tmp);f=d/"captures";f.mkdir()
            for ext in (".png",".json"):(f/("notebook-native-tools"+ext)).write_text("prior")
            v.save(d/"preflight-receipt.json",{"passed":True,"package":app,"serial":c["serial"],"manifest_sha256":"m","host_receipt_sha256":"h","contract_sha256":"c"})
            calls=[]
            def execute(method):
                calls.append(method)
                return (124,"timeout") if kind=="transport" else (0,"FAILURES!!!" if kind=="test" else success(method))
            def collect(expected):
                if kind=="missing":return
                for n in expected:
                    if not (f/n).exists():(f/n).write_text(n)
                if kind=="changed":(f/"notebook-native-tools.png").write_text("tampered")
            def check(*args):
                if kind=="bad-frame":raise ValueError("Background palette not accessibility-modal")
                return {}
            with patch.object(v,"check_frame",side_effect=check),contextlib.redirect_stdout(io.StringIO()):
                if kind=="valid":
                    self.assertEqual(0,r.run_cases(c,d,app,execute,collect))
                    self.assertEqual(2,len(calls));self.assertTrue(v.load(d/"modal-receipt.json")["passed"])
                else:
                    with self.assertRaises(ValueError):r.run_cases(c,d,app,execute,collect)
                    self.assertEqual(1,len(calls));self.assertFalse((d/"modal-receipt.json").exists())
    def test_valid(self):self.exercise("valid")
    def test_transport(self):self.exercise("transport")
    def test_failed_test(self):self.exercise("test")
    def test_missing_frame(self):self.exercise("missing")
    def test_changed_prior(self):self.exercise("changed")
    def test_modal_leakage(self):self.exercise("bad-frame")

if __name__=="__main__":unittest.main(verbosity=2)
