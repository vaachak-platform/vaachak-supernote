#!/usr/bin/env python3
"""Synthetic verifier tests only, not actual Android execution evidence."""
import binascii
import importlib.util
from unittest.mock import patch as patch_environment
import json
from pathlib import Path
import struct
import tempfile
import unittest
import zlib

spec=importlib.util.spec_from_file_location("visual",Path(__file__).with_name("verify-visual-contract.py"))
v=importlib.util.module_from_spec(spec);spec.loader.exec_module(v)


def chunk(kind,value):
    return struct.pack(">I",len(value))+kind+value+struct.pack(">I",binascii.crc32(kind+value)&0xffffffff)


def png(w,h,data,filter_type=0,rgba=False):
    bpp=4 if rgba else 3
    rows=[];prior=bytes(w*bpp)
    for y in range(h):
        row=data[y*w*bpp:(y+1)*w*bpp]
        enc=bytearray()
        for i,x in enumerate(row):
            left=row[i-bpp] if i>=bpp else 0;up=prior[i];upper_left=prior[i-bpp] if i>=bpp else 0
            predictor=[0,left,up,(left+up)//2,v.paeth(left,up,upper_left)][filter_type]
            enc.append((x-predictor)&255)
        rows.append(bytes([filter_type])+enc);prior=row
    return v.PNG_MAGIC+chunk(b"IHDR",struct.pack(">IIBBBBB",w,h,8,6 if rgba else 2,0,0,0))+chunk(b"IDAT",zlib.compress(b"".join(rows)))+chunk(b"IEND",b"")


def log(names,code=0):
    out=[]
    for name in names:
        cls,test=name.split("#")
        for c in [1,code]:
            out += [f"INSTRUMENTATION_STATUS: class={cls}",f"INSTRUMENTATION_STATUS: test={test}",f"INSTRUMENTATION_STATUS_CODE: {c}"]
    return "\n".join(out+[f"OK ({len(names)} tests)","INSTRUMENTATION_CODE: -1"])


def stable_proof(rgb):
    digest=v.hashlib.sha256(rgb).hexdigest()
    return {"version":1,"quiet_ms":5000,"gap_ms":1250,"first_rgb_sha256":digest,
            "second_rgb_sha256":digest,"first_backend":"ui-automation","second_backend":"ui-automation","unstable_pairs":0,
            "native_recovery_actions":0,"attempts":[]}


@patch_environment.dict("os.environ", VAACHAK_STUDY_SERIAL="SNTEST00000001")
class Tests(unittest.TestCase):
    def test_local_device_binding(self):
        self.assertEqual("SNTEST00000001", v.load(v.CONTRACT)["serial"])
        for bad in ("", " ", "unknown", "SN12/34", "emulator-5554", "SNTEST00000001 "):
            with patch_environment.dict("os.environ", VAACHAK_STUDY_SERIAL=bad):
                with self.assertRaises(ValueError):
                    v.load(v.CONTRACT)
        with patch_environment.dict("os.environ", clear=True):
            with self.assertRaises(ValueError):
                v.device_serial()

    def test_design_inventory(self):
        c=v.load(v.CONTRACT);v.assert_contract(c)
        self.assertEqual(27,len(c["groups"]));self.assertEqual(80,len(c["frames"]))
        self.assertEqual(19,sum(map(len,c["expected_tests"].values())))
        self.assertTrue(all(g["status"]=="OPEN" for g in c["groups"]))
        c["groups"][0]["status"]="PASS"
        with self.assertRaises(ValueError):v.assert_contract(c)
    def test_owner_review_is_explicit_and_complete(self):
        c=v.load(v.CONTRACT)
        review={"design_group_decisions":{g["id"]:{"decision":"APPROVED_PARITY","evidence":"Synthetic test only"} for g in c["groups"]}}
        v.require_review_decisions(review,c)
        row=review["design_group_decisions"]["R4-UX-09"]
        row["decision"]="APPROVED_DEVIATION"
        with self.assertRaisesRegex(ValueError,"Missing approved deviation"):v.require_review_decisions(review,c)
        row["deviation"]="Synthetic approved difference";v.require_review_decisions(review,c)
        del review["design_group_decisions"]["R4-UX-10"]
        with self.assertRaisesRegex(ValueError,"Missing exact owner"):v.require_review_decisions(review,c)
    def test_wide_selection_rejects_centered_dialog(self):
        c=v.load(v.CONTRACT);frame="pdf-selection-menu"
        bounds=[560,100,980,1190];crop=[0,0,1000,1200]
        nodes=[{"bounds":bounds}]+[{"text":label,"class":"android.widget.TextView","enabled":True,"clickable":True,
               "bounds":[570,110+i*65,970,170+i*65]} for i,label in enumerate(c["selection_actions"][frame])]
        meta={"nodes":nodes,"active_window_bounds":bounds,"crop":crop,"active_window_kind":"dialog","density":1,"views":[]}
        v.check_active_window(meta,frame,c)
        meta["active_window_bounds"]=[240,100,660,1190];meta["nodes"][0]["bounds"]=meta["active_window_bounds"]
        with self.assertRaisesRegex(ValueError,"edge aligned"):v.check_active_window(meta,frame,c)
    def test_blank_raster_and_distinct_states(self):
        for n in (0,255,120):
            with self.assertRaisesRegex(ValueError,"Blank"):
                v.raster_evidence(png(10,10,bytes([n])*300))
        valid=png(10,10,bytes([0,0,0,255,255,255])*50)
        self.assertEqual((10,10),v.raster_evidence(valid)[:2])
        with self.assertRaisesRegex(ValueError,"identical pixels"):
            v.distinct_frames({"preflight-today":{"rgb_sha256":"same"},"preflight-library":{"rgb_sha256":"same"}})
        v.distinct_frames({"preflight-today":{"rgb_sha256":"one"},"preflight-library":{"rgb_sha256":"two"}})
        # Exact formerly accepted failed-device PNG retained as regression fixture.
        fixture=Path(__file__).with_name("fixtures")/"r4421-black-capture.png"
        with self.assertRaisesRegex(ValueError,"Blank"):
            v.raster_evidence(fixture.read_bytes())

    def test_black_active_dialog_with_visible_background(self):
        c=v.load(v.CONTRACT);f="today-populated";w=h=50
        with tempfile.TemporaryDirectory() as t:
            p=Path(t)
            raster=bytearray([255]*(w*h*3))
            for y in range(10,40):
                raster[(y*w+10)*3:(y*w+40)*3]=bytes(30*3)
            (p/(f+".png")).write_bytes(png(w,h,raster))
            d={"id":f,"package":c["physical_package"],"sdk":27,"model":c["device"],"screen_width":w,"screen_height":h,
                "crop":[0,0,w,h],"width":w,"height":h,"density":1,"scaled_density":1,"font_scale":1,"orientation":1,
                "locale":"en-US","text_preset":"STANDARD","capture_backend":"ui-automation","stable_window_observations":4,
                "active_window_kind":"dialog","active_window_bounds":[10,10,40,40],"nodes":[{"bounds":[10,10,40,40]}],"views":[],"facts":{}}
            v.save(p/(f+".json"),d)
            with self.assertRaisesRegex(ValueError,"active dialog raster"):v.check_frame(p,f,c)

    def test_scenario_parser(self):
        names=["C#first","C#second"]
        raw="".join(v.SCENARIO_MARKER+n+" ===\n"+log([n])+"\n" for n in names)
        outcomes,errors=v.scenario_results(raw,names)
        self.assertFalse(errors)
        self.assertTrue(all(x["status"]=="PASS" for x in outcomes.values()))
        self.assertTrue(v.scenario_results(raw,names[::-1])[1])
        self.assertTrue(v.scenario_results(raw.split(v.SCENARIO_MARKER+names[1])[0],names)[1])
        self.assertTrue(v.scenario_results(raw+raw,names)[1])
        self.assertTrue(v.scenario_results(raw.replace("STATUS_CODE: 0","STATUS_CODE: -2",1),names)[1])

    def test_png_all_filters(self):
        w,h=10,6;data=bytes((i*17)%256 for i in range(w*h*3))
        for f in range(5):
            self.assertEqual((w,h,data),v.pixels(png(w,h,data,f)))
        self.assertEqual(0,v.compare(png(w,h,data,0),png(w,h,data,4))["different_pixels"])
    def test_rgba_same_rgb(self):
        w,h=10,6;data=bytes((i*13)%256 for i in range(w*h*3))
        rgba=b"".join(data[i:i+3]+b"\xff" for i in range(0,len(data),3))
        self.assertEqual(0,v.compare(png(w,h,data),png(w,h,rgba,4,True))["different_pixels"])
    def test_pixel_change_and_explicit_masks(self):
        w,h=10,10;x=bytes(w*h*3);y=bytes([1])+x[1:]
        a,b=png(w,h,x),png(w,h,y)
        self.assertEqual(1,v.compare(a,b)["different_pixels"])
        self.assertEqual(0,v.compare(a,b,[{"rect":[0,0,1,1],"reason":"Owner-reviewed date cell"}])["different_pixels"])
        with self.assertRaises(ValueError):v.compare(a,b,[{"rect":[0,0,10,1],"reason":"Too broad"}])
        with self.assertRaises(ValueError):v.compare(a,b,[{"rect":[0,0,1,1],"reason":""}])
        with self.assertRaises(ValueError):v.compare(a,b,[{"rect":[-1,0,1,1],"reason":"Out of frame"}])
    def test_bad_png_and_resolution(self):
        a=png(5,5,bytes(75))
        with self.assertRaises(ValueError):v.pixels(a[:-1])
        with self.assertRaises(ValueError):v.compare(a,png(4,5,bytes(60)))
        invalid=bytearray(a);invalid[32]^=1
        with self.assertRaises(ValueError):v.pixels(bytes(invalid))
    def test_exact_instrumentation_results(self):
        names=["A#one","A#two"]
        self.assertEqual(names,v.actual_tests(log(names),names))
        for bad in [log(names,-3),log(names,-2),log(["A#one","A#one"]),log(["A#one"]),log(names).replace("OK (2 tests)","FAILURES!!!"),log(names).replace("INSTRUMENTATION_CODE: -1","INSTRUMENTATION_CODE: 0")]:
            with self.assertRaises(ValueError):v.actual_tests(bad,names)
    def test_partial_instrumentation_reporting(self):
        names=["A#one","A#two","A#three","A#four"]
        data=log(names).replace("INSTRUMENTATION_STATUS: test=two\nINSTRUMENTATION_STATUS_CODE: 0","INSTRUMENTATION_STATUS: test=two\nINSTRUMENTATION_STATUS_CODE: -2").replace("INSTRUMENTATION_STATUS: test=three\nINSTRUMENTATION_STATUS_CODE: 0","INSTRUMENTATION_STATUS: test=three\nINSTRUMENTATION_STATUS_CODE: -3")
        rows,errors=v.instrumentation_results(data,names)
        self.assertEqual(["PASS","FAIL","SKIPPED","PASS"],[r["status"] for r in rows.values()])
        self.assertTrue(errors)
        self.assertEqual("INVALID",v.instrumentation_results(log(["A#one","A#one"]),["A#one"])[0]["A#one"]["status"])
        self.assertEqual("MISSING",v.instrumentation_results(log(["A#one"]),["A#one","A#two"])[0]["A#two"]["status"])

    def test_notebook_visible_pixels(self):
        labels=["Pen","Eraser","Undo","Redo","Reader controls","Save & back"]
        tools=[{"label":label,"bounds":[i*60,0,(i+1)*60,60]} for i,label in enumerate(labels)]
        m={"crop":[0,0,360,60],"density":1.0,"facts":{"writable_area_lower_bound":.8,"visible_edit_field":False,"tools":tools,"interactions":["Eraser","Pen","Undo","Redo","Reader controls"]},
            "nodes":[{"description":t["label"],"bounds":t["bounds"],"enabled":True,"clickable":True} for t in tools]}
        size=360*60*3
        v.verify_notebook(m,png(360,60,bytes([0,0,0,255,255,255])*(size//6)))
        with self.assertRaisesRegex(ValueError,"no visible raster"):v.verify_notebook(m,png(360,60,bytes([255])*size))
        m["nodes"][0]["clickable"]=False
        with self.assertRaisesRegex(ValueError,"accessibility"):v.verify_notebook(m,png(360,60,bytes([0,0,0,255,255,255])*(size//6)))

    def test_marked_notebook_raster(self):
        w=h=100
        m={"crop":[0,0,w,h],"facts":{"fixture_ink_count":1,"surface_bounds":[0,0,w,h]}}
        white=bytearray([255]*(w*h*3))
        with self.assertRaisesRegex(ValueError,"mark absent"):v.verify_marked_canvas(m,w,h,white)
        for x in range(30,66):
            white[(44*w+x)*3:(44*w+x)*3+3]=bytes(3)
        v.verify_marked_canvas(m,w,h,white)
        m["facts"]["fixture_ink_count"]=0
        with self.assertRaisesRegex(ValueError,"fixture mark"):v.verify_marked_canvas(m,w,h,white)

    def test_reader_sheet_requires_real_geometry_and_modal_accessibility(self):
        c=v.load(v.CONTRACT)
        crop=[0,0,1200,1200];panel=[0,300,1200,1200]
        frame="reader-controls"
        nodes=[{"bounds":crop}]
        for i,label in enumerate(c["reader_actions"][frame]):
            x,y=(i%5)*200,300+(i//5)*150
            nodes.append({"description":label,"bounds":[x,y,x+150,y+120],"clickable":True,"enabled":True})
        m={"crop":crop,"active_window_bounds":crop,"active_window_kind":"activity","density":1.0,
           "nodes":nodes,"views":[],"facts":{"same_window":True,"reader_controls_bounds":panel}}
        v.check_active_window(m,frame,c)
        m["facts"]["same_window"]=False
        with self.assertRaisesRegex(ValueError,"same-window"):v.check_active_window(m,frame,c)
        m["facts"]["same_window"]=True
        nodes.append({"description":"Pen","clickable":True})
        with self.assertRaisesRegex(ValueError,"accessibility-modal"):v.check_active_window(m,frame,c)

    def test_active_dialog_geometry_and_required_window(self):
        c=v.load(v.CONTRACT)
        crop=[0,0,250,250]; bounds=[10,10,240,240]
        m={"crop":crop,"active_window_bounds":bounds,"active_window_kind":"dialog","density":1.412500023841858,"views":[],
           "nodes":[{"bounds":bounds},{"class":"android.widget.Button","text":"Save","bounds":[20,100,130,185],"enabled":True,"clickable":True},
                    {"class":"android.widget.Button","text":"Cancel","bounds":[130,100,230,185],"enabled":True,"clickable":True}]}
        v.check_active_window(m,"tutor-preferences",c)
        m["nodes"][1]["bounds"]=[20,100,130,132] # actual observed 32px
        with self.assertRaisesRegex(ValueError,"below 56"):v.check_active_window(m,"tutor-preferences",c)
        m["nodes"][1]["bounds"]=[20,100,130,185]
        m["nodes"][2]["bounds"]=[120,100,230,185]
        with self.assertRaisesRegex(ValueError,"Overlapping"):v.check_active_window(m,"tutor-preferences",c)
        m["nodes"][2]["bounds"]=[130,100,230,185]
        m["nodes"][0]["bounds"]=crop;m["active_window_bounds"]=crop;m["active_window_kind"]="activity"
        with self.assertRaisesRegex(ValueError,"Expected active dialog"):v.check_active_window(m,"tutor-preferences",c)

    def test_geometry(self):
        c=v.load(v.CONTRACT)
        with tempfile.TemporaryDirectory() as tmp:
            p=Path(tmp);f="empty-standard-today"
            (p/(f+".png")).write_bytes(png(10,10,bytes([0,0,0,255,255,255])*50))
            d={"id":f,"package":c["physical_package"],"sdk":27,"model":c["device"],"screen_width":10,"screen_height":10,
                "crop":[0,0,10,10],"width":10,"height":10,"density":2.0,"scaled_density":2.0,"font_scale":1.0,"orientation":1,"locale":"en-US","text_preset":"STANDARD",
                "capture_backend":"ui-automation","stable_window_observations":4,"active_window_kind":"activity","active_window_bounds":[0,0,10,10],"nodes":[{"text":"Today","bounds":[0,0,10,10]}],"views":[],"facts":{"violations":[],"layout_bounds":[[0,0,4,10],[6,0,10,10]],"navigation":[{"label":s,"width_dp":56,"height_dp":60,"fully_visible":True,"selected":s=="Today"}for s in ["Today","Library","Notes","Tutor","Practice","Settings"]]}}
            d["capture_stability"]=stable_proof(bytes([0,0,0,255,255,255])*50);d["rejected_capture_attempts"]=0
            v.save(p/(f+".json"),d);v.check_frame(p,f,c)
            d["facts"]["layout_bounds"]=[[0,0,7,10],[6,0,10,10]]
            v.save(p/(f+".json"),d)
            with self.assertRaisesRegex(ValueError,"panes overlap"):v.check_frame(p,f,c)
            d["facts"]["layout_bounds"]=[[0,0,4,10],[6,0,10,10]]
            d["facts"]["navigation"][0]["height_dp"]=59
            v.save(p/(f+".json"),d)
            with self.assertRaises(ValueError):v.check_frame(p,f,c)
            d["facts"]["navigation"][0]["height_dp"]=60
            view={"button":True,"enabled":True,"bounds":[0,0,112,120],"visible_bounds":[0,0,112,120],"text":"Read","ellipsized":False,"color":-16777216}
            d["views"]=[view];v.save(p/(f+".json"),d);v.check_frame(p,f,c)
            d["density"]=1.412500023841858
            d["views"]=[dict(view,bounds=[0,0,80,84],visible_bounds=[0,0,80,84])]
            v.save(p/(f+".json"),d)
            with self.assertRaisesRegex(ValueError,"below 56"):v.check_frame(p,f,c)
            d["views"]=[dict(view,bounds=[0,0,80,85],visible_bounds=[0,0,80,85])]
            v.save(p/(f+".json"),d);v.check_frame(p,f,c)
            d["density"]=2.0
            d["views"]=[view,dict(view,text="Details")]
            v.save(p/(f+".json"),d)
            with self.assertRaises(ValueError):v.check_frame(p,f,c)
            d["views"]=[dict(view,ellipsized=True)]
            v.save(p/(f+".json"),d)
            with self.assertRaises(ValueError):v.check_frame(p,f,c)
    def test_complete_synthetic_capture_and_approved_golden_flow(self):
        # Exercise the complete report/provenance/comparison pipeline in a
        # private temporary directory. These are deliberately synthetic bytes.
        import contextlib
        import io
        import shutil
        original_contract=v.CONTRACT
        with tempfile.TemporaryDirectory() as tmp:
            try:
                root=Path(tmp);e=root/"evidence";e.mkdir();frames=e/"captures";frames.mkdir()
                reference=e/"reference";reference.mkdir()
                (reference/"fixture.txt").write_text("Synthetic reference for verifier only")
                v.save(reference/"SOURCE_INVENTORY.json",{"commit":"25c3b36ed014c682a748b239184a18221e38dc24",
                    "files":[{"path":"fixture.txt","sha256":v.sha(reference/"fixture.txt")}]})
                c=v.load(original_contract)
                c["original_reference_inventory_sha256"]=v.sha(reference/"SOURCE_INVENTORY.json")
                v.CONTRACT=root/"synthetic-contract.json";v.save(v.CONTRACT,c)
                run_id="run0123456789ab"; actual_package=v.package_for_run(c["physical_package"],run_id)
                sw,sh=360,420
                for index,frame in enumerate(c["frames"]):
                    raster=bytes([index,index,index])+bytes([0,0,0,255,255,255])*(sw*sh//2-1)+bytes([255,255,255])
                    (frames/(frame+".png")).write_bytes(png(sw,sh,raster))
                    target=frame.rsplit("-",1)[1].capitalize()
                    crop=[0,0,sw,sh];bounds=crop;kind="activity";facts={};views=[]
                    nodes=[{"text":"Synthetic fixture","bounds":crop}]
                    if frame.startswith("empty-"):
                        facts={"violations":[],"layout_bounds":[[0,0,170,400],[190,0,360,400]],"navigation":[{"label":label,"width_dp":56,"height_dp":60,"fully_visible":True,"selected":label==target}
                            for label in ["Today","Library","Notes","Tutor","Practice","Settings"]]}
                    if frame=="notebook-native-tools":
                        labels=["Pen","Eraser","Undo","Redo","Reader controls","Save & back"]
                        tools=[{"label":label,"bounds":[i*60,0,(i+1)*60,60]} for i,label in enumerate(labels)]
                        facts={"writable_area_lower_bound":.8,"visible_edit_field":False,"tools":tools,"interactions":["Eraser","Pen","Undo","Redo","Reader controls"]}
                        nodes+=[{"description":t["label"],"bounds":t["bounds"],"enabled":True,"clickable":True} for t in tools]
                        facts.update(fixture_ink_count=1,surface_bounds=crop)
                        raster=bytearray(raster)
                        for x in range(int(.30*sw),int(.65*sw)):
                            i=(int(.44*sh)*sw+x)*3
                            raster[i:i+3]=bytes(3)
                        raster=bytes(raster)
                        (frames/(frame+".png")).write_bytes(png(sw,sh,raster))
                    for key in ("dialog_actions","selection_actions","reader_actions"):
                        if frame not in c[key]:continue
                        if key=="reader_actions":
                            bounds=crop;kind="activity";nodes=[{"bounds":bounds}]
                            facts={"same_window":True,"reader_controls_bounds":[0,200,sw,sh]}
                        else:
                            bounds=[1,1,sw-1,sh-1];kind="dialog";nodes=[{"bounds":bounds}]
                        for i,label in enumerate(c[key][frame]):
                            x=2+(i%5)*70;y=(202 if key=="reader_actions" else 2)+(i//5)*70
                            nodes.append({"class":"android.widget.Button" if key=="dialog_actions" else "android.widget.TextView",
                                "text":label,"bounds":[x,y,x+60,y+60],"enabled":True,"clickable":True})
                    for label in c["activity_actions"].get(frame,[]):
                        nodes.append({"text":label,"bounds":[5,5,120,80],"clickable":True,"enabled":True})
                        views.append({"text":label})
                    if frame in ("document-edited","planner-preview"):
                        text="R42 edited author" if frame=="document-edited" else "1. Synthetic plan"
                        nodes.append({"text":text,"bounds":[5,5,100,80]});views.append({"text":text})
                    v.save(frames/(frame+".json"),{"id":frame,"package":actual_package,"sdk":27,"model":c["device"],
                        "screen_width":sw,"screen_height":sh,"crop":crop,"width":sw,"height":sh,"density":1,"scaled_density":1,
                        "font_scale":1,"orientation":1,"locale":"en-US","text_preset":"STANDARD","stable_window_observations":4,
                        "capture_backend":"ui-automation","capture_stability":stable_proof(raster),"rejected_capture_attempts":0,"active_window_kind":kind,"active_window_bounds":bounds,"nodes":nodes,"views":views,"facts":facts})
                for key,names in c["expected_tests"].items():(e/(key+".instrumentation.log")).write_text("".join(v.SCENARIO_MARKER+n+" ===\n"+log([n])+"\n" for n in names))
                for name in ("visual-test-app.apk","visual-test-instrumentation.apk","candidate-manifest.json"):(e/name).write_text("Synthetic verifier fixture, not an APK")
                v.save(e/"host-candidate.json",{"manifest_sha256":v.sha(e/"candidate-manifest.json"),"qa_run_id":run_id})
                v.save(e/"physical-coverage.json",{"passed":True,"gate_failures":[],"changed_lines":{"covered":705,"missed":54},
                    "r4_changed_lines":{"covered":449,"missed":11},"r431_changed_lines":{"covered":5,"missed":0,"files":[{"source_matched":True,"path":"app/src/main/java/dev/jraghavan/inkread/StudyHomeActivity.kt","covered":c["password_repair_lines"]}]},
                    "r44_changed_lines":{"covered":10,"missed":0,"files":[{"source_matched":True}]},
                    "r442_changed_lines":{"covered":10,"missed":0,"files":[{"source_matched":True}]},
                    "r46_changed":{"covered":10,"missed":0,"files":[{"source_matched":True}]},
                    "r48_changed":{"covered":10,"missed":0,"files":[{"source_matched":True}]},
                    "r49_changed":{"covered":10,"missed":0,"files":[{"source_matched":True}]},
                    "r410_changed":{"covered":10,"missed":0,"files":[{"source_matched":True}]},
                    "r411_changed":{"covered":10,"missed":0,"files":[{"source_matched":True}]},
                    "r412_changed":{"covered":10,"missed":0,"files":[{"source_matched":True}]},
                    "r414_changed":{"covered":10,"missed":0,"files":[{"source_matched":True}]},
                    "historical_retained":{k:{"covered":10,"missed":0,"files":[{"source_matched":True}]} for k in ("r4","r431","r44","r442")}})
                pf=e/"notebook-preflight";pf.mkdir();(pf/"captures").mkdir()
                pfapp=v.package_for_run(c["physical_package"],"run9876543210ab")
                shutil.copy(frames/"notebook-native-tools.png",pf/"captures/notebook-native-tools.png")
                pfmeta=v.load(frames/"notebook-native-tools.json");pfmeta["package"]=pfapp
                v.save(pf/"captures/notebook-native-tools.json",pfmeta)
                (pf/"notebook.instrumentation.log").write_text(log(c["expected_tests"]["notebook"]))
                for name in ("visual-test-app.apk","visual-test-instrumentation.apk"): (pf/name).write_text("Synthetic preflight fixture")
                v.save(pf/"preflight-receipt.json",{"passed":True,"serial":c["serial"],"package":pfapp,
                    "manifest_sha256":v.sha(e/"candidate-manifest.json"),"host_receipt_sha256":v.sha(e/"host-candidate.json"),
                    "contract_sha256":v.sha(v.CONTRACT),"native_recovery_actions":0,
                    "files":{str(x.relative_to(pf)):v.sha(x) for x in pf.rglob("*") if x.is_file()}})
                v.verify_notebook_preflight(e,dict(c,physical_package=actual_package))
                original=(pf/"notebook.instrumentation.log").read_text()
                (pf/"notebook.instrumentation.log").write_text("tamper")
                with self.assertRaises(ValueError):v.verify_notebook_preflight(e,dict(c,physical_package=actual_package))
                (pf/"notebook.instrumentation.log").write_text(original)
                for method,ids,log_name in v.modal_preflight_cases(c):
                    (pf/log_name).write_text(log([method]))
                    for frame in ids:
                        shutil.copy(frames/(frame+".png"),pf/"captures"/(frame+".png"))
                        meta=v.load(frames/(frame+".json"));meta["package"]=pfapp
                        v.save(pf/"captures"/(frame+".json"),meta)
                prior=v.load(pf/"preflight-receipt.json")
                modal_names={n for _,_,n in v.modal_preflight_cases(c)}|{str(x.relative_to(pf)) for x in (pf/"captures").iterdir()}
                v.save(pf/"modal-receipt.json",{"passed":True,**{k:prior[k] for k in ("serial","package","manifest_sha256","host_receipt_sha256","contract_sha256")},
                    "notebook_receipt_sha256":v.sha(pf/"preflight-receipt.json"),"files":{n:v.sha(pf/n) for n in modal_names}})
                v.verify_modal_preflight(e,dict(c,physical_package=actual_package))
                modal_log=pf/"modal-notebook.instrumentation.log";old_modal=modal_log.read_text()
                modal_log.write_text("tamper")
                with self.assertRaises(ValueError):v.verify_modal_preflight(e,dict(c,physical_package=actual_package))
                modal_log.write_text(old_modal)
                files=[*frames.iterdir(),*(e/n for n in ("empty.instrumentation.log","workflow.instrumentation.log","notebook.instrumentation.log",
                    "visual-test-app.apk","visual-test-instrumentation.apk","physical-coverage.json","host-candidate.json","candidate-manifest.json","notebook-preflight/preflight-receipt.json","notebook-preflight/modal-receipt.json"))]
                def receipt():v.save(e/"capture-receipt.json",{"contract_sha256":v.sha(v.CONTRACT),"serial":c["serial"],
                    "package":actual_package,"files":{str(p.relative_to(e)):v.sha(p) for p in files}})
                receipt()
                with contextlib.redirect_stdout(io.StringIO()):
                    self.assertEqual(2,v.run(e,None))
                    report=v.load(e/"visual-qualification.json")
                    self.assertTrue(report["automated_capture_passed"]);self.assertFalse(report["parity_passed"])
                    golden=root/"golden";shutil.copytree(frames,golden);shutil.copy(e/"capture-receipt.json",golden/"capture-receipt.json")
                    proposal=v.load(e/"golden-proposal.json")
                    v.save(golden/"approval.json",{"status":"OWNER_APPROVED","owner_approval":"Synthetic verifier only, not user approval",
                        "contract_sha256":v.sha(v.CONTRACT),"approved_capture_receipt_sha256":v.sha(golden/"capture-receipt.json"),"frames":proposal["frames"],
                        "design_group_decisions":{g["id"]:{"decision":"APPROVED_PARITY","evidence":"Synthetic fixture only"} for g in c["groups"]}})
                    self.assertEqual(1,v.run(e,golden))
                    self.assertIn("fresh isolated run",str(v.load(e/"visual-qualification.json")["blocking_errors"]))
                    run_id="run7654321098ab"
                    actual_package=v.package_for_run(c["physical_package"],run_id)
                    for fp in frames.glob("*.json"):
                        v.save(fp,dict(v.load(fp),package=actual_package))
                    v.save(e/"host-candidate.json",dict(v.load(e/"host-candidate.json"),qa_run_id=run_id))
                    v.save(pf/"preflight-receipt.json",dict(v.load(pf/"preflight-receipt.json"),host_receipt_sha256=v.sha(e/"host-candidate.json")))
                    v.save(pf/"modal-receipt.json",dict(v.load(pf/"modal-receipt.json"),host_receipt_sha256=v.sha(e/"host-candidate.json"),
                           notebook_receipt_sha256=v.sha(pf/"preflight-receipt.json")))
                    receipt()
                    self.assertEqual(2,v.run(e,golden))
                    self.assertTrue(v.load(e/"visual-qualification.json")["golden_comparison_passed"])
                    self.assertFalse(v.load(e/"visual-qualification.json")["parity_passed"])
                    original=v.load(golden/"approval.json")
                    altered=v.load(golden/"approval.json")
                    altered["frames"][c["frames"][0]]["masks"]=[[0,0,1,1]]
                    v.save(golden/"approval.json",altered)
                    self.assertEqual(1,v.run(e,golden))
                    self.assertIn("unmasked native comparisons",str(v.load(e/"visual-qualification.json")["blocking_errors"]))
                    v.save(golden/"approval.json",original)
                    changed=frames/(c["frames"][0]+".png");changed.write_bytes(png(sw,sh,bytes([1])+bytes(sw*sh*3-1)));receipt()
                    self.assertEqual(1,v.run(e,golden))
                    changed.unlink()
                    self.assertEqual(1,v.run(e,None))
            finally:v.CONTRACT=original_contract

    def test_r47_independent_pixels_and_recovery(self):
        rgb=bytes([0,0,0,255,255,255])*50
        meta={"capture_backend":"ui-automation","capture_stability":stable_proof(rgb),"rejected_capture_attempts":0}
        self.assertEqual(0,v.check_stability(meta,"today-populated",rgb))
        for key,value in (("quiet_ms",4999),("gap_ms",1249),("first_rgb_sha256","0"*64),
                          ("second_backend","view-draw"),("unstable_pairs",1),("native_recovery_actions",1)):
            proof=stable_proof(rgb);proof[key]=value
            with self.assertRaises(ValueError):v.check_stability(dict(meta,capture_stability=proof),"today-populated",rgb)
        with self.assertRaises(ValueError):v.check_stability(meta,"today-populated",b"changed")
        proof=stable_proof(rgb);proof["native_recovery_actions"]=1
        proof["attempts"]=[{"kind":"rejected-raster","elapsed_ms":5500},{"kind":"native-palette-reopen","elapsed_ms":6000}]
        self.assertEqual(1,v.check_stability(dict(meta,capture_stability=proof,rejected_capture_attempts=1),"notebook-native-tools",rgb))
        with self.assertRaises(ValueError):v.check_stability(dict(meta,capture_stability=proof,rejected_capture_attempts=1),"reader-controls",rgb)
        proof["attempts"].reverse()
        with self.assertRaises(ValueError):v.check_stability(dict(meta,capture_stability=proof,rejected_capture_attempts=1),"notebook-native-tools",rgb)

    def test_frame_inventory_in_source(self):
        import re
        app=Path(__file__).resolve().parents[1]/"app/src"
        text=(app/"deviceQaTest/java/dev/jraghavan/inkread/StudyReaderDeviceTest.kt").read_text()
        contract=v.load(v.CONTRACT)
        source_set=set(re.findall(r'StudyVisualCapture\.shot\([^,]+,\s*"([^"]+)"',text))
        source_set.update(["epub-selection-menu","pdf-selection-menu","notebook-native-tools"])
        visual=(app/"visualQaTest/java/dev/jraghavan/inkread/StudyVisualContractTest.kt").read_text()
        source_set.update(re.findall(r'StudyVisualCapture\.shot\([^,]+,\s*"(preflight-[^"]+)"',visual))
        source_set.update(re.findall(r'Triple\("[^"]+",\s*"((?:pdf|epub)-reader-controls)"',text))
        source_set.update(f"empty-{p}-{s}" for p in ["standard","large","extra-large"] for s in ["today","library","notes","tutor","practice","settings"])
        self.assertEqual(set(contract["frames"]),source_set)
        self.assertEqual(set(contract["expected_tests"]["workflow"]),
            {"dev.jraghavan.inkread.StudyReaderDeviceTest#"+n for n in re.findall(r"@Test\s+fun\s+(\w+)\(",text)})


if __name__=="__main__":unittest.main(verbosity=2)
