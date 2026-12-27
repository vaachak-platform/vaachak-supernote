#!/usr/bin/env python3
"""Fresh isolated R4.7 native notebook visual preflight; no device resets or retries."""
import importlib.util
import json
from pathlib import Path
import subprocess
import sys

spec=importlib.util.spec_from_file_location("visual",Path(__file__).with_name("verify-visual-contract.py"))
v=importlib.util.module_from_spec(spec);spec.loader.exec_module(v)

def run(adb,serial,app,contract_path,evidence,manifest,host):
    c=v.load(contract_path);v.assert_contract(c)
    v.require(serial==c["serial"]==v.device_serial(),"Wrong device")
    v.require(app==v.package_for_run(c["physical_package"],app.rsplit(".",1)[-1]),"Wrong QA package")
    h=v.load(host)
    v.require(h["manifest_sha256"]==v.sha(manifest) and app!=v.package_for_run(c["physical_package"],h["qa_run_id"]),"Preflight candidate/identity mismatch")
    c=dict(c,physical_package=app)
    def command(*args,timeout=30):
        return subprocess.check_output([adb,*args],timeout=timeout)
    def device():
        rows=[line.split()[:2] for line in command("devices").decode().splitlines()[1:] if line.strip()]
        v.require(rows==[[serial,"device"]],"Exactly one authorized physical device required")
    device()
    method=c["expected_tests"]["notebook"][0]
    args=[adb,"-s",serial,"shell","am","instrument","-w","-r","-e","class",method,app+".test/androidx.test.runner.AndroidJUnitRunner"]
    try:
        result=subprocess.run(args,stdout=subprocess.PIPE,stderr=subprocess.STDOUT,text=True,timeout=300)
        code,raw=result.returncode,result.stdout
    except subprocess.TimeoutExpired as e:
        raw=e.stdout or b""
        code,raw=124,(raw.decode(errors="replace") if isinstance(raw,bytes) else raw)+"\nINSTRUMENTATION_ABORTED: transport timeout"
    (evidence/"notebook.instrumentation.log").write_text(raw)
    print(raw,flush=True)
    device()
    frames=evidence/"captures";frames.mkdir()
    expected={"notebook-native-tools.png","notebook-native-tools.json"}
    try:
        listing=command("-s",serial,"shell","run-as",app,"ls","-1","files/r43-visual-captures").decode().splitlines()
        v.require(set(listing)<=expected,"Unexpected isolated preflight captures")
        for n in sorted(listing):
            (frames/n).write_bytes(command("-s",serial,"exec-out","run-as",app,"cat","files/r43-visual-captures/"+n))
    except subprocess.CalledProcessError:
        # Failed instrumentation often has not produced a capture directory.
        if code==0:
            v.actual_tests(raw,[method])
            raise
    v.require(code==0,"Notebook preflight transport failed")
    v.actual_tests(raw,[method])
    v.require({p.name for p in frames.iterdir()}==expected,"Missing actual notebook preflight frames")
    proof=v.check_frame(frames,"notebook-native-tools",c)
    files=["notebook.instrumentation.log","visual-test-app.apk","visual-test-instrumentation.apk",
           "captures/notebook-native-tools.png","captures/notebook-native-tools.json"]
    v.save(evidence/"preflight-receipt.json",{"passed":True,"serial":serial,"package":app,
        "manifest_sha256":v.sha(manifest),"host_receipt_sha256":v.sha(host),"contract_sha256":v.sha(contract_path),
        "native_recovery_actions":proof["native_recovery_actions"],"files":{n:v.sha(evidence/n) for n in files}})
    print("PASS: separate actual native notebook screenshot preflight")
    return 0

if __name__=="__main__":
    try: sys.exit(run(*sys.argv[1:4],*map(Path,sys.argv[4:])))
    except (ValueError,KeyError,TypeError,OSError,subprocess.SubprocessError) as exc:
        print("STOP: notebook preflight:",exc,file=sys.stderr)
        sys.exit(1)
