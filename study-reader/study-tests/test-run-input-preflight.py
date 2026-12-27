#!/usr/bin/env python3
"""Actual targeted preflight orchestration and receipt tests with synthetic transport logs."""
import importlib.util
from unittest.mock import patch as patch_environment
from pathlib import Path
import tempfile
import unittest
import io
import contextlib
import json
import subprocess
import sys

HERE=Path(__file__).resolve().parent
spec=importlib.util.spec_from_file_location("preflight",HERE/"run-input-preflight.py")
with patch_environment.dict("os.environ", VAACHAK_STUDY_SERIAL="SNTEST00000001"):
    r=importlib.util.module_from_spec(spec);spec.loader.exec_module(r)
v=r.v

def log(name,status=0):
    cls,method=name.split("#")
    prefix=f"INSTRUMENTATION_STATUS: class={cls}\nINSTRUMENTATION_STATUS: test={method}\n"
    return prefix+"INSTRUMENTATION_STATUS_CODE: 1\n"+prefix+f"INSTRUMENTATION_STATUS_CODE: {status}\n"+("OK (1 test)\n" if not status else "FAILURES!!!\n")+"INSTRUMENTATION_CODE: -1\n"

@patch_environment.dict("os.environ", VAACHAK_STUDY_SERIAL="SNTEST00000001")
class Tests(unittest.TestCase):
    def test_fail_fast(self):
        for reason in ("android","transport","missing"):
            with tempfile.TemporaryDirectory() as t,contextlib.redirect_stdout(io.StringIO()):
                calls=[];completed=[]
                def execute(name):
                    calls.append(name)
                    if reason=="android":return 0,log(name,-2)
                    if reason=="transport":return 1,log(name)
                    return 0,"missing test summary"
                with self.assertRaises(ValueError):r.run_cases(Path(t),execute,completed)
                self.assertEqual(r.TESTS[:1],calls);self.assertEqual([],completed)
    def test_partial_failure(self):
        with tempfile.TemporaryDirectory() as t,contextlib.redirect_stdout(io.StringIO()):
            completed=[]
            with self.assertRaises(ValueError):
                r.run_cases(Path(t),lambda name:(0,log(name,0 if name==r.TESTS[0] else -2)),completed)
            self.assertEqual(r.TESTS[:1],completed)
    def test_complete_receipt_and_tampering(self):
        with tempfile.TemporaryDirectory() as t,contextlib.redirect_stdout(io.StringIO()):
            e=Path(t)
            expected=r.PREFIX+"run0123456789ab";full=r.PREFIX+"runabcdef012345"
            for name in r.FILES[:2]:(e/name).write_text("synthetic APK fixture "+name)
            completed=r.run_cases(e,lambda name:(0,log(name)))
            self.assertEqual(r.TESTS,completed)
            receipt={"passed":True,"completed":completed,"serial":r.SERIAL,"package":expected,
                     "manifest_sha256":"manifest","host_receipt_sha256":"host",
                     "files":{name:v.sha(e/name) for name in r.FILES}}
            v.save(e/"transport-preflight-receipt.json",receipt)
            r.verify_receipt(e,"manifest","host",full)
            for a,b,p in (("other","host",full),("manifest","other",full),("manifest","host",expected)):
                with self.assertRaises(ValueError):r.verify_receipt(e,a,b,p)
            (e/r.FILES[-1]).write_text("tampered")
            with self.assertRaises(ValueError):r.verify_receipt(e,"manifest","host",full)
    def test_cli_full_transport_guard(self):
        # Real subprocess/CLI path; simulated adb, not a physical-device claim.
        for mode in ("pass","collision","instrumentation_failure"):
            with self.subTest(mode=mode),tempfile.TemporaryDirectory() as t:
                e=Path(t);pkg=r.PREFIX+"run0123456789ab";full=r.PREFIX+"runabcdef012345"
                (e/"manifest").write_text("exact candidate");(e/"host").write_text("exact host")
                for name in r.FILES[:2]:(e/name).write_text("APK fixture")
                (e/"config.json").write_text(json.dumps({"package":pkg,"mode":mode,"serial":r.SERIAL}))
                fake=e/"adb"
                fake.write_text(r"""#!/usr/bin/env python3
import json,sys
from pathlib import Path
d=Path(__file__).parent;c=json.loads((d/"config.json").read_text());p=c["package"];a=sys.argv[1:]
state=d/"installed.json"
installed=json.loads(state.read_text()) if state.exists() else ([p] if c["mode"]=="collision" else [])
with (d/"commands.jsonl").open("a") as f:f.write(json.dumps(a)+"\n")
if a==["devices"]:print("List of devices attached\n"+c["serial"]+"\tdevice")
elif a[:2]!=["-s",c["serial"]]:sys.exit(90)
elif a[2:4]==["shell","getprop"]:print({"ro.build.version.sdk":"27","ro.product.model":"Supernote A5 X"}[a[-1]])
elif a[2:5]==["shell","pm","list"] and a[5:]==["packages",p]:
    print("\n".join("package:"+n for n in installed)) if installed else None
elif a[2:4]==["install","-t"] and len(a)==5:
    installed.append(p if a[-1].endswith("test-app.apk") else p+".test")
    state.write_text(json.dumps(installed));print("Success")
elif a[2:5]==["shell","am","instrument"] and a[-1]==p+".test/androidx.test.runner.AndroidJUnitRunner":
    cls,method=a[-2].split("#");prefix="INSTRUMENTATION_STATUS: class="+cls+"\nINSTRUMENTATION_STATUS: test="+method+"\n"
    print(prefix+"INSTRUMENTATION_STATUS_CODE: 1")
    print(prefix+"INSTRUMENTATION_STATUS_CODE: "+("-2" if c["mode"]=="instrumentation_failure" else "0"))
    print("FAILURES!!!" if c["mode"]=="instrumentation_failure" else "OK (1 test)")
    print("INSTRUMENTATION_CODE: -1")
else:sys.exit(91)
""")
                fake.chmod(0o700)
                result=subprocess.run([sys.executable,str(HERE/"run-input-preflight.py"),str(fake),r.SERIAL,pkg,full,str(e/"manifest"),str(e/"host"),str(e)],capture_output=True,text=True)
                self.assertEqual(0 if mode=="pass" else 1,result.returncode,result.stdout+result.stderr)
                receipt=json.loads((e/"transport-preflight-receipt.json").read_text())
                self.assertEqual(mode=="pass",receipt["passed"])
                commands=[json.loads(line) for line in (e/"commands.jsonl").read_text().splitlines()]
                installs=[a for a in commands if a[2:3]==["install"]]
                tests=[a for a in commands if a[2:5]==["shell","am","instrument"]]
                self.assertEqual(0 if mode=="collision" else 2,len(installs))
                self.assertEqual(2 if mode=="pass" else 0 if mode=="collision" else 1,len(tests))
                self.assertTrue(all(a[3]=="-t" and "-r" not in a for a in installs))
                self.assertTrue(all("uninstall" not in a and "clear" not in a for a in commands))
                if mode=="pass":r.verify_receipt(e,v.sha(e/"manifest"),v.sha(e/"host"),full)
    def test_run_id_guard(self):
        self.assertTrue(r.accepted_run(r.PREFIX+"run0123456789ab"))
        for bad in (r.PREFIX+"run0123456789ab.test","org.vaachak.supernote.study.readerqa",r.PREFIX+"runbad","org.vaachak.supernote.study.readerqa.r45visualqa.run0123456789ab"):
            self.assertFalse(r.accepted_run(bad))

if __name__=="__main__":unittest.main(verbosity=2)
