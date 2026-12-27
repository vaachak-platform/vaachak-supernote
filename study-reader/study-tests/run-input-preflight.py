#!/usr/bin/env python3
"""Fail-closed targeted physical input preflight on a separate fresh QA package.
The original full 15-case connected suite and coverage gate remain required.
"""
import importlib.util
import hashlib
import json
from pathlib import Path
import re
import subprocess
import sys

HERE=Path(__file__).resolve().parent
spec=importlib.util.spec_from_file_location("visual",HERE/"verify-visual-contract.py")
v=importlib.util.module_from_spec(spec);spec.loader.exec_module(v)
SERIAL=v.device_serial()
PREFIX="org.vaachak.supernote.study.readerqa.r45deviceqa."
TESTS=[
    "dev.jraghavan.inkread.StudyReaderDeviceTest#r44NativeNotebookControlsAndDurableBack",
    "dev.jraghavan.inkread.StudyReaderDeviceTest#r44ReaderControlsPdfEpub",
]
FILES=["transport-test-app.apk","transport-test-instrumentation.apk"]+[t.split("#")[1]+".instrumentation.log" for t in TESTS]

def require(ok,msg):
    if not ok:raise ValueError(msg)

def accepted_run(package):
    return bool(re.fullmatch(re.escape(PREFIX)+r"run[0-9a-f]{12}",package))

def run_cases(evidence,execute,completed=None):
    if completed is None:completed=[]
    for test in TESTS:
        name=test.split("#")[1]+".instrumentation.log"
        status,raw=execute(test)
        (evidence/name).write_text(raw)
        print(raw,flush=True)
        require(status==0,"Physical input instrumentation transport failed: "+test)
        v.actual_tests(raw,[test])
        completed.append(test)
    return completed

def verify_receipt(evidence,manifest_digest,host_digest,full_package):
    path=evidence/"transport-preflight-receipt.json"
    receipt=json.loads(path.read_text())
    require(receipt["passed"] is True and receipt["completed"]==TESTS and receipt["serial"]==SERIAL,"Missing exact successful preflight")
    require(receipt["manifest_sha256"]==manifest_digest and receipt["host_receipt_sha256"]==host_digest,"Preflight candidate mismatch")
    require(accepted_run(receipt["package"]) and accepted_run(full_package) and receipt["package"]!=full_package,"Preflight reused full qualification package")
    require(set(receipt["files"])==set(FILES),"Wrong preflight receipt inventory")
    require(all(v.sha(evidence/name)==digest for name,digest in receipt["files"].items()),"Preflight evidence changed")
    for test in TESTS:
        v.actual_tests((evidence/(test.split("#")[1]+".instrumentation.log")).read_text(),[test])
    return receipt

def main():
    adb,serial,pkg,full_pkg,manifest,host,out=sys.argv[1:]
    out=Path(out);manifest=Path(manifest);host=Path(host)
    require(serial==SERIAL and accepted_run(pkg) and accepted_run(full_pkg) and pkg!=full_pkg,"Wrong or reused isolated QA identity")
    require(not (out/"transport-preflight-receipt.json").exists(),"Do not reuse preflight receipt")
    def call(*args,timeout=30):
        return subprocess.check_output([adb,*args],text=True,timeout=timeout)
    def device():
        rows=[x.split()[:2] for x in call("devices").splitlines()[1:] if x.strip()]
        require(rows==[[serial,"device"]],"Exactly one authorized Supernote required")
        require(call("-s",serial,"shell","getprop","ro.build.version.sdk").strip()=="27","Wrong Android API")
        require(call("-s",serial,"shell","getprop","ro.product.model").strip().replace("_"," ")=="Supernote A5 X","Wrong physical device")
    def packages():
        device()
        return set(call("-s",serial,"shell","pm","list","packages",pkg).splitlines())
    receipt={"passed":False,"completed":[],"serial":serial,"package":pkg,
             "manifest_sha256":v.sha(manifest),"host_receipt_sha256":v.sha(host)}
    try:
        require(not packages(),"Preflight package collision; no uninstall or overwrite")
        target=out/FILES[0];testapk=out/FILES[1]
        require(target.is_file() and testapk.is_file(),"Missing verified preflight APK pair")
        for path,expected in ((target,{"package:"+pkg}),(testapk,{"package:"+pkg,"package:"+pkg+".test"})):
            device()
            install=call("-s",serial,"install","-t",str(path),timeout=180)
            require(install.strip().splitlines() and install.strip().splitlines()[-1]=="Success","Preflight install failed")
            require(packages()==expected,"Unexpected preflight package inventory")
        def execute(method):
            device()
            require(packages()=={"package:"+pkg,"package:"+pkg+".test"},"Preflight APK inventory changed")
            cmd=[adb,"-s",serial,"shell","am","instrument","-w","-r","-e","class",method,pkg+".test/androidx.test.runner.AndroidJUnitRunner"]
            try:
                result=subprocess.run(cmd,capture_output=True,text=True,timeout=360)
                return result.returncode,result.stdout+result.stderr
            except subprocess.TimeoutExpired as e:
                raw=e.stdout or b""
                return 124,(raw.decode(errors="replace") if isinstance(raw,bytes) else raw)+"\nINSTRUMENTATION_ABORTED: timeout"
        run_cases(out,execute,receipt["completed"])
        receipt["files"]={name:v.sha(out/name) for name in FILES}
        receipt["passed"]=True
        v.save(out/"transport-preflight-receipt.json",receipt)
        verify_receipt(out,v.sha(manifest),v.sha(host),full_pkg)
        print("PASS: both actual targeted physical input tests, independent preflight APK identity; full suite still required")
        return 0
    except (ValueError,OSError,subprocess.SubprocessError,KeyError,TypeError) as error:
        receipt["passed"]=False
        receipt["error"]=str(error)
        v.save(out/"transport-preflight-receipt.json",receipt)
        print("STOP: targeted physical input preflight failed; full physical and visual qualification not executed:",error,flush=True)
        return 1
if __name__=="__main__":
    sys.exit(main())
