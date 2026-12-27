#!/usr/bin/env python3
"""Run the exact existing reader controls scenarios before the full visual matrix.
Only a fresh, already-qualified notebook-preflight package is used; no reset/retry.
"""
import importlib.util
from pathlib import Path
import subprocess
import sys

spec=importlib.util.spec_from_file_location("visual",Path(__file__).with_name("verify-visual-contract.py"))
v=importlib.util.module_from_spec(spec);spec.loader.exec_module(v)

def run_cases(c, directory, app, execute, collect):
    receipt=directory/"modal-receipt.json"
    v.require(not receipt.exists(),"Modal preflight receipt already exists")
    prior=v.load(directory/"preflight-receipt.json")
    v.require(prior["passed"] and prior["package"]==app,"Wrong notebook preflight identity")
    frames=directory/"captures"
    expected={"notebook-native-tools"}
    def files(ids):return {f+ext for f in ids for ext in (".png",".json")}
    v.require({p.name for p in frames.iterdir()}==files(expected),"Unexpected initial capture inventory")
    previous={n:v.sha(frames/n) for n in files(expected)}
    for method, additions, log_name in v.modal_preflight_cases(c):
        code,raw=execute(method)
        (directory/log_name).write_text(raw)
        print(raw,flush=True)
        expected.update(additions)
        collect(files(expected))
        v.require(code==0,"Modal preflight transport failed: "+method)
        v.actual_tests(raw,[method])
        v.require({p.name for p in frames.iterdir()}==files(expected),"Incomplete modal preflight capture inventory")
        v.require(all(v.sha(frames/n)==digest for n,digest in previous.items()),"Earlier preflight capture changed")
        for f in additions:
            v.check_frame(frames,f,dict(c,physical_package=app))
        previous={n:v.sha(frames/n) for n in files(expected)}
        print("PASS: modal preflight scenario and actual frame checks:",method,flush=True)
    names={log for _,_,log in v.modal_preflight_cases(c)}|{f"captures/{n}" for n in files(expected)}
    v.save(receipt,{"passed":True,"serial":prior["serial"],"package":app,
        "manifest_sha256":prior["manifest_sha256"],"host_receipt_sha256":prior["host_receipt_sha256"],
        "contract_sha256":prior["contract_sha256"],"notebook_receipt_sha256":v.sha(directory/"preflight-receipt.json"),
        "files":{n:v.sha(directory/n) for n in sorted(names)}})
    return 0

def run(adb,serial,app,contract_path,directory,manifest,host):
    c=v.load(contract_path);v.assert_contract(c)
    prior=v.load(directory/"preflight-receipt.json");h=v.load(host)
    base=c["physical_package"]
    v.require(serial==c["serial"]==v.device_serial() and prior["serial"]==serial,"Wrong device")
    v.require(app==v.package_for_run(base,app.rsplit(".",1)[-1]) and app==prior["package"] and
              app!=v.package_for_run(base,h["qa_run_id"]),"Wrong isolated package")
    v.require(prior["manifest_sha256"]==h["manifest_sha256"]==v.sha(manifest) and
              prior["host_receipt_sha256"]==v.sha(host) and prior["contract_sha256"]==v.sha(contract_path),
              "Wrong preflight candidate evidence")
    v.require(all(v.sha(directory/n)==digest for n,digest in prior["files"].items()),"Notebook preflight evidence mismatch")
    def cmd(*args):return subprocess.check_output([adb,*args],timeout=30)
    def device():
        rows=[line.split()[:2] for line in cmd("devices").decode().splitlines()[1:] if line.strip()]
        v.require(rows==[[serial,"device"]],"Exactly one authorized physical device required")
    def execute(method):
        device()
        args=[adb,"-s",serial,"shell","am","instrument","-w","-r","-e","class",method,app+".test/androidx.test.runner.AndroidJUnitRunner"]
        try:
            result=subprocess.run(args,stdout=subprocess.PIPE,stderr=subprocess.STDOUT,text=True,timeout=900)
            return result.returncode,result.stdout
        except subprocess.TimeoutExpired as exc:
            raw=exc.stdout or b""
            return 124,(raw.decode(errors="replace") if isinstance(raw,bytes) else raw)+"\nINSTRUMENTATION_ABORTED: transport timeout"
    def collect(expected):
        device()
        rows=cmd("-s",serial,"shell","run-as",app,"ls","-1","files/r43-visual-captures").decode().splitlines()
        actual=set(rows)
        v.require(len(rows)==len(actual) and actual<=expected,"Unexpected modal preflight capture inventory")
        local=directory/"captures"
        v.require({p.name for p in local.iterdir()}<=actual,"Earlier preflight capture disappeared")
        for n in sorted(actual):
            data=cmd("-s",serial,"exec-out","run-as",app,"cat","files/r43-visual-captures/"+n)
            v.require(bool(data),"Empty preflight capture")
            path=local/n
            if path.exists():v.require(path.read_bytes()==data,"Earlier preflight capture changed")
            else:path.write_bytes(data)
    return run_cases(c,directory,app,execute,collect)

if __name__=="__main__":
    try:sys.exit(run(*sys.argv[1:4],*map(Path,sys.argv[4:])))
    except (ValueError,KeyError,TypeError,OSError,subprocess.SubprocessError) as exc:
        print("STOP: modal preflight:",exc,file=sys.stderr);sys.exit(1)
