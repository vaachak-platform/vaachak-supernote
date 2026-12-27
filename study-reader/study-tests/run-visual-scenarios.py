#!/usr/bin/env python3
"""Fail-closed execution of one actual instrumentation method at a time.
No uninstall, clear, reset, or retry; failed sessions cannot contaminate later tests.
"""
import importlib.util
import json
from pathlib import Path
import subprocess
import sys

HERE=Path(__file__).resolve().parent
spec=importlib.util.spec_from_file_location("visual",HERE/"verify-visual-contract.py")
v=importlib.util.module_from_spec(spec);spec.loader.exec_module(v)

def run_cases(contract, evidence, execute, collect):
    v.assert_contract(contract)
    previews={}
    outcome={"passed":False,"completed":[]}
    # Initialize exact required logs even when an earlier method stops the run.
    for group in contract["expected_tests"]:
        (evidence/(group+".instrumentation.log")).write_text("")
    try:
        for group, names in contract["expected_tests"].items():
            for name in names:
                print("===== ACTUAL VISUAL SCENARIO:",name,"=====",flush=True)
                code, raw=execute(name)
                with (evidence/(group+".instrumentation.log")).open("a") as f:
                    f.write(v.SCENARIO_MARKER+name+" ===\n"+raw+"\n")
                print(raw,flush=True)
                # Preserve any generated partial evidence even on a test failure.
                collect()
                v.require(code==0,"Instrumentation transport failed: "+name)
                v.actual_tests(raw,[name])
                path=evidence/"captures"
                names_on_disk={p.name for p in path.iterdir()}
                v.require(all(n[:-4]+".json" in names_on_disk for n in names_on_disk if n.endswith(".png")),
                          "Capture missing metadata")
                v.require(all(n[:-5]+".png" in names_on_disk for n in names_on_disk if n.endswith(".json")),
                          "Metadata missing capture")
                for frame in contract["frames"]:
                    if frame+".png" not in names_on_disk: continue
                    if frame in previews:
                        v.require(v.sha(path/(frame+".png"))==previews[frame]["png_sha256"] and
                                  v.sha(path/(frame+".json"))==previews[frame]["metadata_sha256"],
                                  "Earlier scenario capture changed: "+frame)
                    else: previews[frame]=v.check_frame(path,frame,contract)
                v.distinct_frames(previews)
                if group=="empty":
                    empty={x for x in contract["frames"] if x.startswith(("empty-","preflight-"))}
                    v.require(set(previews)==empty,"Preflight/shell capture inventory did not pass")
                outcome["completed"].append(name)
                print("PASS: scenario and all collected frame checks:",name,flush=True)
        v.require(set(previews)==set(contract["frames"]),"Incomplete visual frame inventory")
        outcome["passed"]=True
        return 0
    except (ValueError,OSError,subprocess.SubprocessError,KeyError,TypeError) as e:
        outcome["error"]=str(e)
        print("STOP: visual scenario failed; no subsequent scenario executed:",e,flush=True)
        return 1
    finally:
        v.save(evidence/"scenario-run.json",outcome)

def main():
    adb,serial,app,contract_path,evidence=sys.argv[1:]
    contract=v.load(contract_path); evidence=Path(evidence)
    v.require(serial==contract["serial"]==v.device_serial() and app==v.package_for_run(contract["physical_package"],app.rsplit(".",1)[-1]),"Wrong isolated QA identity")
    contract=dict(contract,physical_package=app)
    path=evidence/"captures";path.mkdir()
    expected={f+ext for f in contract["frames"] for ext in (".png",".json")}
    def check_device():
        raw=subprocess.check_output([adb,"devices"],text=True,timeout=20)
        rows=[line.split()[:2] for line in raw.splitlines()[1:] if line.strip()]
        v.require(rows==[[serial,"device"]],"Exactly one authorized physical device required")
    def execute(name):
        check_device()
        command=[adb,"-s",serial,"shell","am","instrument","-w","-r","-e","class",name,app+".test/androidx.test.runner.AndroidJUnitRunner"]
        try:
            result=subprocess.run(command,stdout=subprocess.PIPE,stderr=subprocess.STDOUT,text=True,timeout=900)
            return result.returncode,result.stdout
        except subprocess.TimeoutExpired as e:
            raw=e.stdout or b""
            return 124,(raw.decode("utf-8",errors="replace") if isinstance(raw,bytes) else raw)+"\nINSTRUMENTATION_ABORTED: transport timeout"
    def collect():
        check_device()
        listing=subprocess.run([adb,"-s",serial,"shell","run-as",app,"ls","-1","files/r43-visual-captures"],
                               capture_output=True,text=True,timeout=30)
        if listing.returncode:
            raise ValueError("No readable QA capture directory: "+listing.stderr.strip())
        actual=set(listing.stdout.splitlines())
        v.require(actual<=expected,"Unexpected QA capture inventory: "+str(sorted(actual-expected)))
        v.require(set(p.name for p in path.iterdir())<=actual,"Prior generated capture disappeared")
        for name in sorted(actual):
            data=subprocess.check_output([adb,"-s",serial,"exec-out","run-as",app,"cat","files/r43-visual-captures/"+name],timeout=30)
            target=path/name
            v.require(bool(data),"Empty capture file: "+name)
            if target.exists():v.require(target.read_bytes()==data,"Prior generated capture changed: "+name)
            else: target.write_bytes(data)
    return run_cases(contract,evidence,execute,collect)

if __name__=="__main__":
    sys.exit(main())
