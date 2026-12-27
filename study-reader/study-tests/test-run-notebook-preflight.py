import importlib.util
from unittest.mock import patch as patch_environment
import tempfile
from pathlib import Path
import unittest
from unittest.mock import patch
from types import SimpleNamespace
s=importlib.util.spec_from_file_location("preflight",Path(__file__).with_name("run-notebook-preflight.py"))
p=importlib.util.module_from_spec(s);s.loader.exec_module(p)
@patch_environment.dict("os.environ", VAACHAK_STUDY_SERIAL="SNTEST00000001")
class Tests(unittest.TestCase):
    def test_fail_closed_real_failure_and_device(self):
        c=p.v.load(p.v.CONTRACT)
        app=p.v.package_for_run(c["physical_package"],"run123456abcdef")
        serial=c["serial"]
        with tempfile.TemporaryDirectory() as tmp:
            d=Path(tmp);manifest=d/"manifest.json";manifest.write_text("{}")
            host=d/"host.json";p.v.save(host,{"manifest_sha256":p.v.sha(manifest),"qa_run_id":"run000000000000"})
            with patch.object(p.subprocess,"check_output",return_value=b"List of devices attached\nother\tdevice\n"),patch.object(p.subprocess,"run") as runner:
                with self.assertRaises(ValueError):p.run("adb",serial,app,p.v.CONTRACT,d,manifest,host)
                runner.assert_not_called()
            with patch.object(p.subprocess,"check_output",side_effect=[f"List of devices attached\n{serial}\tdevice\n".encode(),f"List of devices attached\n{serial}\tdevice\n".encode(),b""]),patch.object(p.subprocess,"run",return_value=SimpleNamespace(returncode=0,stdout="FAILURES!!!\n")):
                with self.assertRaises(ValueError):p.run("adb",serial,app,p.v.CONTRACT,d,manifest,host)
                self.assertTrue((d/"notebook.instrumentation.log").is_file())
                self.assertFalse((d/"preflight-receipt.json").exists())
    def test_successful_transport_fixture_and_bad_pixels(self):
        c=p.v.load(p.v.CONTRACT);app=p.v.package_for_run(c["physical_package"],"run123456abcdef")
        serial=c["serial"];method=c["expected_tests"]["notebook"][0];cls,name=method.split("#")
        prefix=f"INSTRUMENTATION_STATUS: class={cls}\nINSTRUMENTATION_STATUS: test={name}\n"
        log=prefix+"INSTRUMENTATION_STATUS_CODE: 1\n"+prefix+"INSTRUMENTATION_STATUS_CODE: 0\nOK (1 test)\nINSTRUMENTATION_CODE: -1\n"
        for good in (True,False):
            with self.subTest(good=good),tempfile.TemporaryDirectory() as tmp:
                d=Path(tmp);manifest=d/"manifest.json";manifest.write_text("{}")
                host=d/"host.json";p.v.save(host,{"manifest_sha256":p.v.sha(manifest),"qa_run_id":"run000000000000"})
                for n in ("visual-test-app.apk","visual-test-instrumentation.apk"):(d/n).write_text("synthetic transport fixture")
                rows=f"List of devices attached\n{serial}\tdevice\n".encode()
                listing=b"notebook-native-tools.json\nnotebook-native-tools.png\n"
                with patch.object(p.subprocess,"check_output",side_effect=[rows,rows,listing,b"{}",b"synthetic frame"]),patch.object(p.subprocess,"run",return_value=SimpleNamespace(returncode=0,stdout=log)),patch.object(p.v,"check_frame",side_effect=None if good else ValueError("blank raster"),return_value={"native_recovery_actions":0}):
                    if good:
                        self.assertEqual(0,p.run("adb",serial,app,p.v.CONTRACT,d,manifest,host))
                        self.assertTrue(p.v.load(d/"preflight-receipt.json")["passed"])
                    else:
                        with self.assertRaisesRegex(ValueError,"blank raster"):p.run("adb",serial,app,p.v.CONTRACT,d,manifest,host)
                        self.assertFalse((d/"preflight-receipt.json").exists())
if __name__=="__main__":unittest.main(verbosity=2)
