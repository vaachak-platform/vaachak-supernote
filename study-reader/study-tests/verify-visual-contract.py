#!/usr/bin/env python3
"""R4.3 independent actual-device visual evidence and approved golden comparison.
Standard library only. Never builds a golden, accepts a proposed baseline, or
converts outstanding design obligations to PASS from screenshots alone.
"""
import argparse
import binascii
import hashlib
import html
import json
import math
import os
from pathlib import Path
import re
import struct
import sys
import zlib

HERE = Path(__file__).resolve().parent
CONTRACT = HERE / "visual-contract-r43.json"
GEOMETRY = ("screen_width", "screen_height", "crop", "width", "height", "density",
            "scaled_density", "font_scale", "orientation", "locale", "text_preset", "sdk", "model")
PNG_MAGIC = b"\x89PNG\r\n\x1a\n"


def require(ok, message):
    if not ok:
        raise ValueError(message)


def sha(path):
    with Path(path).open("rb") as stream:
        return hashlib.file_digest(stream, "sha256").hexdigest()


def device_serial():
    value = os.environ.get("VAACHAK_STUDY_SERIAL", "")
    require(re.fullmatch(r"SN[A-Za-z0-9]{12}", value),
            "Set VAACHAK_STUDY_SERIAL locally to the authorized A5 X serial")
    return value


def load(path):
    data = json.loads(Path(path).read_text(encoding="utf-8"))
    if isinstance(data, dict) and data.get("serial") == "${VAACHAK_STUDY_SERIAL}" and "frames" in data and "groups" in data:
        data["serial"] = device_serial()
    return data


def save(path, value):
    Path(path).write_text(json.dumps(value, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")


def package_for_run(base, run_id):
    require(base=="org.vaachak.supernote.study.readerqa.r45visualqa"
            and isinstance(run_id,str) and re.fullmatch(r"run[0-9a-f]{12}",run_id),"Invalid visual QA run identity")
    return base+"."+run_id

def assert_contract(contract):
    require(contract.get("capture_policy")=={"version":1,"quiet_ms":5000,"pair_gap_ms":1250,"notebook_native_recovery_limit":1}, "Missing R4.7 capture reliability policy")
    frames = contract["frames"]
    groups = contract["groups"]
    require(contract["schema"] == 1 and len(frames) == len(set(frames)) == 80, "Invalid frame contract")
    require({"preflight-today","preflight-library"} <= set(frames), "Missing physical capture preflight")
    require(all(re.fullmatch(r"[a-z0-9][a-z0-9-]{1,79}", x) for x in frames), "Invalid frame ID")
    require([g["id"] for g in groups] == [f"R4-UX-{i:02d}" for i in range(1,28)], "27-row design inventory changed")
    require(all(g["frames"] and set(g["frames"]) <= set(frames) and g["approved_requirement"] and g["outstanding"]
                and g["status"] == "OPEN" for g in groups), "Design gaps must be retained until explicitly resolved")
    require(set().union(*(set(g["frames"]) for g in groups)) == set(frames), "Untraced frame")
    require(sum(map(len,contract["expected_tests"].values())) == 19, "Wrong visual suite inventory")
    require(set(contract["dialog_actions"])=={"cards-import-preview","questions-import-preview","epub-ink-inventory","exam-rules","exam-submit-confirm","tutor-preferences","diagnostic-setup","text-note-editor","exam-setup-fields"}, "Wrong dialog inventory")
    require(contract.get("activity_actions")=={"note-from-selection":["Create linked notebook from selection"],"tutor-from-selection":["Discard reader excerpt"],"text-note-register":["Edit text note"],"highlight-register":["Remove passage from register"],"epub-text-note-register":["Return to selection start"],"settings-library-storage":["Browse library"],"settings-tutor-practice":["Learning preferences"],"tutor-populated":["Browse learning path"],"register-type-notes":["Type: Text notes"],"register-type-highlights":["Type: Highlighted passages"],"register-no-match":["Clear search"],"exam-answer-review":["Back to exams"],"tutor-topic-detail":["Start lesson"],"diagnostic-active":["Submit diagnostic"]}, "Missing R4.10 visible selection routes")
    require(set(contract["selection_actions"])=={"pdf-selection-menu","epub-selection-menu"}, "Wrong selection inventory")
    require(set(contract["reader_actions"])=={"reader-controls","pdf-reader-controls","epub-reader-controls"}, "Wrong reader-control inventory")
    require(all(v and len(v)==len(set(v)) for group in ("dialog_actions","selection_actions","reader_actions") for v in contract[group].values()), "Invalid active control inventory")


def require_review_decisions(approval, contract):
    """Owner dispositions are explicit; visual evidence alone is never consent."""
    decisions=approval.get("design_group_decisions")
    require(isinstance(decisions,dict) and set(decisions)=={g["id"] for g in contract["groups"]},
            "Missing exact owner design group disposition")
    for group,row in decisions.items():
        require(isinstance(row,dict) and row.get("decision") in {"APPROVED_PARITY","APPROVED_DEVIATION"}
                and isinstance(row.get("evidence"),str) and row["evidence"].strip(),"Unresolved owner design group: "+group)
        if row["decision"]=="APPROVED_DEVIATION":
            require(isinstance(row.get("deviation"),str) and row["deviation"].strip(),"Missing approved deviation: "+group)


def instrumentation_results(log, expected):
    """Return each test's raw outcome while failing the group on any invalid inventory."""
    fields = {}
    starts = {name:0 for name in expected}
    ends = {name:[] for name in expected}
    errors = []
    for raw in log.splitlines():
        line = raw.strip()
        if line.startswith("INSTRUMENTATION_STATUS: "):
            key, sep, value = line[len("INSTRUMENTATION_STATUS: "):].partition("=")
            if sep and key in ("class", "test"):
                fields[key] = value
        elif line.startswith("INSTRUMENTATION_STATUS_CODE: "):
            try: code = int(line.rsplit(" ",1)[1])
            except ValueError:
                errors.append("Malformed instrumentation status"); fields={}; continue
            name = fields.get("class","") + "#" + fields.get("test","")
            if set(fields)!={"class","test"} or name not in starts:
                errors.append(f"Unexpected instrumentation identity: {name} code={code}")
            elif code == 1: starts[name] += 1
            elif code in (0,-1,-2,-3,-4): ends[name].append(code)
            else: errors.append(f"Unexpected instrumentation status: {name} code={code}")
            fields={}
    outcomes={}
    for name in expected:
        begin,terminal=starts[name],ends[name]
        # An ignored test can legitimately emit a skip without a start; never a pass.
        if len(terminal)==1 and terminal[0] in (-3,-4) and begin in (0,1): status="SKIPPED"
        elif begin==1 and terminal==[0]: status="PASS"
        elif begin==1 and len(terminal)==1 and terminal[0] in (-1,-2): status="FAIL"
        elif begin==0 and not terminal: status="MISSING"
        else: status="INVALID"
        outcomes[name]={"status":status,"starts":begin,"terminal_codes":terminal}
        if status!="PASS": errors.append(f"{name}: {status} (starts={begin}, ends={terminal})")
    if len(re.findall(r"(?m)^INSTRUMENTATION_CODE: -1\s*$",log))!=1:
        errors.append("Missing or duplicate normal instrumentation completion")
    if not re.search(r"(?m)^\s*OK \("+str(len(expected))+r" tests?\)\s*$",log):
        errors.append("Missing successful test summary")
    if re.search(r"(?m)^\s*(FAILURES!!!|INSTRUMENTATION_FAILED:|INSTRUMENTATION_ABORTED:)",log):
        errors.append("Instrumentation reported a run failure")
    return outcomes,errors


SCENARIO_MARKER = "=== R45 SCENARIO "
def scenario_results(log, expected):
    """Raw AndroidJUnitRunner invocation per scenario; no generated successful summaries."""
    segments = re.split(r"(?m)^=== R45 SCENARIO ([A-Za-z0-9_.$]+#[A-Za-z0-9_]+) ===\s*$", log)
    outcomes = {name:{"status":"MISSING","starts":0,"terminal_codes":[]} for name in expected}
    errors = []
    require(not segments[0].strip(),"Unexpected scenario output before first invocation")
    seen = []
    for name, raw in zip(segments[1::2],segments[2::2]):
        if name not in outcomes or name in seen:
            errors.append("Unexpected or repeated scenario: "+name)
            continue
        seen.append(name)
        parsed, failures = instrumentation_results(raw,[name])
        outcomes[name] = parsed[name]
        errors.extend(failures)
    if seen != expected:
        errors.append("Incomplete or reordered scenario inventory")
    if any(outcomes[n]["status"] != "PASS" for n in expected):
        errors.append("Individual visual scenario not passed")
    return outcomes, errors

def raster_evidence(data):
    """Decode actual pixels; a blank screenshot cannot pass on UI metadata alone."""
    w,h,rgb = pixels(data)
    dark = light = 0
    # Fast path for monochrome frames, with exact intensity scan if needed.
    minimum = max(1,w*h//10000)
    for a,b,c in zip(rgb[0::3],rgb[1::3],rgb[2::3]):
        level=(a+b+c)//3
        dark += level <= 80
        light += level >= 175
        if dark >= minimum and light >= minimum:
            break
    require(dark >= minimum and light >= minimum, "Blank or insufficient contrast in screenshot raster")
    return w,h,rgb

def distinct_frames(previews):
    for a,b in (("preflight-today","preflight-library"),
                ("pdf-multipage-overlay","pdf-next-page-overlay"),
                ("pdf-multipage-overlay","pdf-selection-menu"),
                ("pdf-next-page-overlay","pdf-selection-menu")):
        if a in previews and b in previews:
            require(previews[a]["rgb_sha256"] != previews[b]["rgb_sha256"],
                    "Distinct screen states returned identical pixels: "+a+" / "+b)

def actual_tests(log, expected):
    outcomes,errors=instrumentation_results(log,expected)
    require(not errors,"; ".join(errors))
    return sorted(name for name,row in outcomes.items() if row["status"]=="PASS")


def png_chunks(data):
    require(data.startswith(PNG_MAGIC), "Bad PNG signature")
    pos, header, payload, ended = 8, None, [], False
    while pos < len(data):
        require(pos+12 <= len(data), "Truncated PNG chunk")
        n=struct.unpack_from(">I",data,pos)[0]
        require(pos+12+n<=len(data),"Truncated PNG data")
        kind=data[pos+4:pos+8]; value=data[pos+8:pos+8+n]
        require(binascii.crc32(kind+value)&0xffffffff==struct.unpack_from(">I",data,pos+8+n)[0],"PNG CRC mismatch")
        if header is None:
            require(kind==b"IHDR" and n==13,"Missing PNG IHDR");header=struct.unpack(">IIBBBBB",value)
        elif kind==b"IDAT": payload.append(value)
        elif kind==b"IEND":
            require(n==0 and pos+12==len(data),"Invalid PNG ending");ended=True;break
        elif kind[0] & 32 == 0: # reject unimplemented critical chunks (e.g. palette)
            raise ValueError("Unsupported critical PNG chunk")
        pos+=12+n
    require(header is not None and payload and ended,"Incomplete PNG")
    w,h,depth,color,comp,filt,interlace=header
    require(0<w<=8192 and 0<h<=8192 and w*h<=20_000_000 and depth==8 and color in (2,6)
            and comp==filt==interlace==0,"Expected bounded Android RGB/RGBA8 non-interlaced screenshot")
    return w,h,(3 if color==2 else 4),b"".join(payload)


def paeth(a,b,c):
    p=a+b-c;pa=abs(p-a);pb=abs(p-b);pc=abs(p-c)
    return a if pa<=pb and pa<=pc else b if pb<=pc else c


def pixels(data):
    w,h,bpp,payload=png_chunks(data)
    rowlen=w*bpp;expected=(rowlen+1)*h
    decoder=zlib.decompressobj();raw=decoder.decompress(payload,expected+1)
    require(len(raw)==expected and decoder.eof and not decoder.unused_data and not decoder.unconsumed_tail,
            "Unexpected PNG raster length")
    prev=bytearray(rowlen);out=bytearray()
    for y in range(h):
        off=y*(rowlen+1);typ=raw[off];cur=bytearray(raw[off+1:off+1+rowlen])
        require(typ<=4,"Invalid PNG filter")
        if typ==1:
            for x in range(bpp,rowlen):cur[x]=(cur[x]+cur[x-bpp])&255
        elif typ==2:
            cur=bytearray((a+b)&255 for a,b in zip(cur,prev))
        elif typ==3:
            for x in range(rowlen):cur[x]=(cur[x]+((cur[x-bpp] if x>=bpp else 0)+prev[x])//2)&255
        elif typ==4:
            for x in range(rowlen):
                cur[x]=(cur[x]+paeth(cur[x-bpp] if x>=bpp else 0,prev[x],prev[x-bpp] if x>=bpp else 0))&255
        prev=cur
        if bpp==3: out.extend(cur)
        else:
            require(all(a==255 for a in cur[3::4]),"Screenshot has nonopaque alpha")
            rgb=bytearray(w*3);rgb[0::3]=cur[0::4];rgb[1::3]=cur[1::4];rgb[2::3]=cur[2::4];out.extend(rgb)
    return w,h,bytes(out)


def mask_rows(w,h,masks):
    # No inferred masks. Explicit approved rectangles only; do not mask whole screens.
    rows={}
    for m in masks:
        require(set(m)=={"rect","reason"} and isinstance(m["reason"],str) and m["reason"].strip(),"Unjustified mask")
        r=m["rect"];require(len(r)==4 and all(type(x) is int for x in r),"Bad mask coordinates")
        x0,y0,x1,y1=r
        require(0<=x0<x1<=w and 0<=y0<y1<=h,"Out-of-bounds mask")
        for y in range(y0,y1): rows.setdefault(y,[]).append((x0,x1))
    total=0
    for y,ranges in rows.items():
        merged=[]
        for a,b in sorted(ranges):
            if merged and a<=merged[-1][1]:merged[-1]=(merged[-1][0],max(b,merged[-1][1]))
            else:merged.append((a,b))
        rows[y]=merged;total+=sum(b-a for a,b in merged)
    require(total*100<=w*h*2,"Masks exceed 2% of frame; new owner-reviewed policy required")
    return rows,total


def compare(a,b,masks=()):
    # Different PNG compression is not a pixel difference; no resizing or fuzzy threshold.
    aw,ah,_,_=png_chunks(a);bw,bh,_,_=png_chunks(b)
    require((aw,ah)==(bw,bh),"Golden resolution mismatch")
    rows,masked=mask_rows(aw,ah,masks)
    # Decode even identical PNG bytes: malformed raster may not qualify.
    w,h,old=pixels(a)
    if a==b: return {"different_pixels":0,"unmasked_pixels":w*h-masked,"masked_pixels":masked}
    _,_,new=pixels(b)
    different=0
    for y in range(h):
        base=y*w*3;cur=0
        for lo,hi in rows.get(y,[])+[(w,w)]:
            p=base+cur*3;q=base+lo*3
            one,two=old[p:q],new[p:q]
            if one!=two:
                different+=sum(one[k:k+3]!=two[k:k+3] for k in range(0,len(one),3))
            cur=hi
    return {"different_pixels":different,"unmasked_pixels":w*h-masked,"masked_pixels":masked}


def check_active_window(meta, frame, contract):
    """Active window accessibility, not background Activity measurements.
    Structural comparison only; does not establish owner pixel approval."""
    nodes=meta["nodes"]; bounds=meta["active_window_bounds"]; crop=meta["crop"]
    require(len(bounds)==4 and all(type(x) is int for x in bounds), "Invalid active window bounds")
    x0,y0,x1,y1=bounds
    require(crop[0]<=x0<x1<=crop[2] and crop[1]<=y0<y1<=crop[3], "Active window outside capture")
    require(nodes[0].get("bounds")==bounds, "Active window root mismatch")
    kind="activity" if bounds==crop else "dialog"
    require(meta["active_window_kind"]==kind, "Active window kind mismatch")
    required={}
    for key in ("dialog_actions","selection_actions","reader_actions"):
        if frame in contract[key]:
            required[key]=contract[key][frame]
    in_window = frame in contract["reader_actions"] and contract["contract_id"] in {"SN-V2-D07-ASSURANCE-R4.8","SN-V2-D07-ASSURANCE-R4.10","SN-V2-D07-ASSURANCE-R4.11","SN-V2-D07-ASSURANCE-R4.12"}
    if in_window:
        require(kind=="activity", "Reader controls must use the focused reader window")
        panel=meta.get("facts",{}).get("reader_controls_bounds")
        require(meta.get("facts",{}).get("same_window") is True and isinstance(panel,list) and len(panel)==4
                and all(type(x) is int for x in panel), "Missing measured same-window reader sheet")
        a,b,c,d=panel
        require(a==crop[0] and c==crop[2] and crop[1]<=b<d==crop[3], "Reader controls are not docked to bottom")
        x0,y0,x1,y1=panel
        palette_only={"Pen","Highlight","Eraser","Lasso","Define","Undo","Redo","Reader controls",
                      "Collapse / move tools","Tools — tap to open, drag to move"}
        require(not any(n.get("description") in palette_only for n in nodes),
                "Background palette not accessibility-modal")
    elif required:
        require(kind=="dialog", "Expected active dialog or reader sheet, not background Activity")
    if frame=="document-edited":
        require(kind=="activity" and any(n.get("text")=="R42 edited author" for n in nodes)
                and any(v.get("text")=="R42 edited author" for v in meta["views"]), "Edited author not visible in active Activity")
    if frame=="planner-preview":
        first={n.get("text","") for n in nodes if n.get("text","").startswith("1. ")}
        require(kind=="activity" and first and any(v.get("text") in first for v in meta["views"]), "Planner preview not visible in active Activity")
    if frame in contract.get("activity_actions",{}):
        require(kind=="activity","Selection destination must be the active Study screen")
        for label in contract["activity_actions"][frame]:
            entries=[n for n in nodes if n.get("text")==label and n.get("clickable") and n.get("enabled")]
            require(len(entries)==1,"Missing active R4.10 destination control: "+label)
            a,b,c,d=entries[0]["bounds"]
            require(x0<=a<c<=x1 and y0<=b<d<=y1 and c-a>=math.ceil(56*meta["density"]) and d-b>=math.ceil(60*meta["density"]), "R4.10 control clipped or undersized")
            require(any(v.get("text")==label for v in meta["views"]),"Missing real Activity action: "+label)
    if frame in contract["selection_actions"] and contract["contract_id"] in {"SN-V2-D07-ASSURANCE-R4.11","SN-V2-D07-ASSURANCE-R4.12"} and (crop[2]-crop[0])/meta["density"]>=720:
        require(kind=="dialog" and x0>=crop[0]+(crop[2]-crop[0])*.45 and
                x1>=crop[2]-math.ceil(40*meta["density"]) and x1-x0<=(crop[2]-crop[0])*.55,
                "Wide selection panel is not edge aligned")
    if kind!="dialog" and not in_window:return
    visible=[n for n in nodes if n.get("enabled") and n.get("clickable")]
    width=math.ceil(56*meta["density"]); height=math.ceil(60*meta["density"])
    def measure(n):
        a,b,c,d=n["bounds"]
        label=n.get("text") or n.get("description") or n.get("class")
        require(x0<=a<c<=x1 and y0<=b<d<=y1, "Active dialog control clipped: "+str(label))
        require(c-a>=width and d-b>=height, "Active dialog control below 56×60dp: "+str(label))
    # Standard framework buttons and real editing fields must meet the same approved
    # target as Activity actions, even when the focused window is a dialog.
    for n in visible:
        if n.get("class") in ("android.widget.Button","android.widget.EditText"):measure(n)
    for key,labels in required.items():
        matched=[]
        for label in labels:
            entries=[n for n in visible if (n.get("text")==label or n.get("description")==label)
                and (key!="dialog_actions" or n.get("class")=="android.widget.Button")]
            require(len(entries)==1, "Missing/ambiguous active "+key+" control: "+label)
            measure(entries[0]);matched.append(entries[0])
        for i,n in enumerate(matched):
            a,b,c,d=n["bounds"]
            for m in matched[i+1:]:
                e,f,g,h=m["bounds"]
                require(min(c,g)<=max(a,e) or min(d,h)<=max(b,f), "Overlapping active dialog controls")

def check_stability(m, frame, rgb):
    """Verify the two separately observed Android raster digests against saved pixels."""
    proof=m.get("capture_stability",{})
    digest=hashlib.sha256(rgb).hexdigest()
    require(proof.get("version")==1 and type(proof.get("quiet_ms")) is int and proof["quiet_ms"]>=5000
            and type(proof.get("gap_ms")) is int and proof["gap_ms"]>=1250,
            "Missing quiet window / independently sampled raster stability")
    require(proof.get("first_rgb_sha256")==proof.get("second_rgb_sha256")==digest,
            "Independent sampled raster digests disagree with saved pixels")
    require(proof.get("first_backend") in ("ui-automation","shell-screencap") and proof.get("second_backend")==m.get("capture_backend") and proof.get("second_backend") in ("ui-automation","shell-screencap"),"Unverified actual capture backend")
    recovery=proof.get("native_recovery_actions")
    require(type(recovery) is int and 0<=recovery<=(1 if frame=="notebook-native-tools" else 0),
            "Unexpected native recovery action")
    attempts=proof.get("attempts")
    require(isinstance(attempts,list) and all(isinstance(x,dict) and type(x.get("elapsed_ms")) is int
            and x["elapsed_ms"]>=5000 and x.get("kind") in {"rejected-raster","unstable-pair","native-palette-reopen"}
            for x in attempts),"Malformed actual capture attempts")
    require([x["elapsed_ms"] for x in attempts]==sorted(x["elapsed_ms"] for x in attempts),"Reordered capture attempts")
    require(sum(x["kind"]=="native-palette-reopen" for x in attempts)==recovery,
            "Native recovery action not accounted for")
    require(type(m.get("rejected_capture_attempts")) is int and 0<=m["rejected_capture_attempts"]<5
            and sum(x["kind"]=="rejected-raster" for x in attempts)==m["rejected_capture_attempts"],
            "Rejected platform captures not accounted for")
    require(type(proof.get("unstable_pairs")) is int and proof["unstable_pairs"]>=0
            and sum(x["kind"]=="unstable-pair" for x in attempts)==proof["unstable_pairs"],"Unstable pairs not accounted for")
    if recovery:
        require(any(x["kind"]=="rejected-raster" for x in attempts[:next(i for i,x in enumerate(attempts) if x["kind"]=="native-palette-reopen")]),
                "Recovery without preceding rejected actual raster")
    return recovery


def check_frame(path,frame,contract):
    png=path/(frame+".png");meta=path/(frame+".json")
    m=load(meta);data=png.read_bytes();w,h,rgb=raster_evidence(data)
    require(m.get("capture_backend") in ("ui-automation","shell-screencap"), "Missing verified platform capture backend")
    require(m["id"]==frame and m["package"]==contract["physical_package"] and m["sdk"]==27
            and m["model"].replace("_"," ")==contract["device"],"Wrong frame identity")
    require((m["width"],m["height"])==(w,h),"Frame dimensions mismatch")
    x0,y0,x1,y1=m["crop"]
    require(all(type(x) is int for x in m["crop"]) and 0<=x0<x1<=m["screen_width"] and 0<=y0<y1<=m["screen_height"]
            and (x1-x0,y1-y0)==(w,h),"Invalid content crop")
    require(all(k in m for k in GEOMETRY) and all(math.isfinite(m[k]) and m[k]>0 for k in ("density","scaled_density","font_scale")),"Missing device geometry")
    require(isinstance(m["nodes"],list) and m["nodes"] and isinstance(m["views"],list),"Missing actual UI tree")
    require(m.get("stable_window_observations")==4,"Missing stable isolated window evidence")
    check_active_window(m,frame,contract)
    reader_sheet = frame in contract["reader_actions"] and contract["contract_id"] in {"SN-V2-D07-ASSURANCE-R4.8","SN-V2-D07-ASSURANCE-R4.10","SN-V2-D07-ASSURANCE-R4.11","SN-V2-D07-ASSURANCE-R4.12"}
    if m["active_window_kind"]=="dialog" or reader_sheet:
        a,b,c,d=(m["facts"]["reader_controls_bounds"] if reader_sheet else m["active_window_bounds"]);a-=x0;c-=x0;b-=y0;d-=y0
        region=b"".join(rgb[(y*w+a)*3:(y*w+c)*3] for y in range(b,d))
        dark=light=0;minimum=max(1,(c-a)*(d-b)//10000)
        for rr,gg,bb in zip(region[0::3],region[1::3],region[2::3]):
            level=(rr+gg+bb)//3
            dark+=level<=80;light+=level>=175
            if dark>=minimum and light>=minimum:break
        require(dark>=minimum and light>=minimum,"Blank or insufficient contrast in active dialog raster")
    # Measure actual surface geometry across every captured shell. Scroll-edge
    # clipping is allowed; a fully visible principal action must meet the
    # approved dimensions and cannot overlap another fully visible action.
    full=[]
    for view in m["views"]:
        if not view.get("button") or not view.get("enabled"):continue
        bx0,by0,bx1,by1=view["bounds"];vx0,vy0,vx1,vy1=view["visible_bounds"]
        if vx1-vx0<bx1-bx0 or vy1-vy0<by1-by0:continue
        require(bx1-bx0>=math.ceil(56*m["density"]) and by1-by0>=math.ceil(60*m["density"]),
                "Fully visible primary action below 56×60dp: "+view["text"])
        require(not view["ellipsized"],"Ellipsized visible primary action: "+view["text"])
        require(view["color"] in (-16777216,-1),"Non-monochrome principal action: "+view["text"])
        for label,(ax0,ay0,ax1,ay1) in full:
            require(min(bx1,ax1)<=max(bx0,ax0) or min(by1,ay1)<=max(by0,ay0),
                    "Overlapping visible primary actions: "+label+" / "+view["text"])
        full.append((view["text"],view["bounds"]))
    if frame.startswith("empty-"):
        labels=["Today","Library","Notes","Tutor","Practice","Settings"]
        nav=m["facts"]["navigation"];target=frame.rsplit("-",1)[1].capitalize()
        require([n["label"] for n in nav]==labels and [n["label"] for n in nav if n["selected"]]==[target],"Navigation design mismatch")
        require(not m["facts"]["violations"] and all(n["width_dp"]>=56 and n["height_dp"]>=60 and n["fully_visible"] for n in nav),"Navigation geometry/design failure")
        panes=m["facts"].get("layout_bounds")
        if contract["contract_id"] in {"SN-V2-D07-ASSURANCE-R4.6","SN-V2-D07-ASSURANCE-R4.7","SN-V2-D07-ASSURANCE-R4.8","SN-V2-D07-ASSURANCE-R4.10","SN-V2-D07-ASSURANCE-R4.11","SN-V2-D07-ASSURANCE-R4.12"} and target in {"Today","Tutor","Practice","Settings"}:
            require(isinstance(panes,list) and len(panes)==2,"Missing actual two-pane evidence")
            require(all(len(b)==4 and all(type(n) is int for n in b) and x0<=b[0]<b[2]<=x1 and y0<=b[1]<b[3] for b in panes),"Invalid actual pane bounds")
            require(panes[0][2]<=panes[1][0],"Actual dashboard/settings panes overlap")
    if frame=="notebook-native-tools":
        verify_notebook(m,png.read_bytes())
        if contract["contract_id"] in {"SN-V2-D07-ASSURANCE-R4.8","SN-V2-D07-ASSURANCE-R4.10","SN-V2-D07-ASSURANCE-R4.11","SN-V2-D07-ASSURANCE-R4.12"}:verify_marked_canvas(m,w,h,rgb)
    recovered=check_stability(m,frame,rgb)
    return {"native_recovery_actions":recovered,"png_sha256":sha(png),"rgb_sha256":hashlib.sha256(rgb).hexdigest(),"metadata_sha256":sha(meta),"geometry":{k:m[k] for k in GEOMETRY},
            "visible_ellipsized":[v["text"] for v in m["views"] if v.get("ellipsized")]}


def verify_notebook(m,data):
    facts=m["facts"]
    required={"Pen","Eraser","Undo","Redo","Reader controls","Save & back"}
    require(.7<=facts["writable_area_lower_bound"]<=1 and not facts["visible_edit_field"] and
            facts.get("interactions")==["Eraser","Pen","Undo","Redo","Reader controls"],"Notebook geometry/interaction contract failure")
    tools=facts["tools"]
    require(len(tools)==6 and {t["label"] for t in tools}==required,"Notebook tool inventory failure")
    w,h,rgb=pixels(data);ox,oy,_,_=m["crop"]
    annotated=[]
    for tool in tools:
        label=tool["label"]; x0,y0,x1,y1=tool["bounds"]
        require(x1-x0>=math.ceil(60*m["density"]) and y1-y0>=math.ceil(60*m["density"]),
                "Notebook tool below approved target: "+label)
        require(any(n.get("description")==label and n.get("enabled") and n.get("clickable") and n.get("bounds")==tool["bounds"]
                    for n in m["nodes"]),"Notebook accessibility/geometry mismatch: "+label)
        require(ox<=x0<x1<=ox+w and oy<=y0<y1<=oy+h and all(type(x) is int for x in tool["bounds"]),
                "Notebook tool outside capture: "+label)
        require(all(min(x1,a)<=max(x0,c) or min(y1,b)<=max(y0,d) for c,d,a,b in annotated),
                "Overlapping notebook tools: "+label)
        annotated.append((x0,y0,x1,y1))
        # The inner region excludes borders; a blank/white screenshot cannot pass via metadata.
        mx=max(1,(x1-x0)//5);my=max(1,(y1-y0)//5)
        a,b,c,d=x0-ox+mx,y0-oy+my,x1-ox-mx,y1-oy-my
        require(a<c and b<d,"Notebook tool has no interior: "+label)
        count=sum(max(rgb[(y*w+x)*3:(y*w+x)*3+3])<235 for y in range(b,d) for x in range(a,c))
        require(count>=max(1,math.ceil((c-a)*(d-b)*.01)),"Notebook tool has no visible raster evidence: "+label)



def verify_marked_canvas(meta,w,h,rgb):
    """Require dark AND light pixels along the independently seeded central stroke.
    A visible palette or bookmark alone cannot satisfy this canvas requirement."""
    facts=meta["facts"]
    b=facts.get("surface_bounds")
    require(facts.get("fixture_ink_count")==1 and isinstance(b,list) and len(b)==4
            and all(type(n) is int for n in b),"Missing actual committed notebook fixture mark")
    ox,oy,rx,ry=meta["crop"]
    x0,y0,x1,y1=b
    require(ox<=x0<x1<=rx and oy<=y0<y1<=ry,"Invalid notebook surface geometry")
    sw,sh=x1-x0,y1-y0
    a=int(x0+.33*sw)-ox;c=int(x0+.62*sw)-ox
    top=int(y0+.41*sh)-oy;bottom=int(y0+.47*sh)-oy
    require(0<=a<c<=w and 0<=top<bottom<=h,"Invalid marked canvas region")
    # Multiple columns must contain the expected horizontal ink, not an isolated artifact.
    columns=0; light=0
    for x in range(a,c):
        dark=False
        for y in range(top,bottom):
            level=sum(rgb[(y*w+x)*3:(y*w+x)*3+3])//3
            dark=dark or level<=80
            light+=level>=175
        columns+=dark
    require(columns>=math.ceil((c-a)*.7) and light>=math.ceil((c-a)*(bottom-top)*.4),
            "Committed synthetic notebook mark absent from actual platform raster")


def reference_for(frame):
    group=frame.split("-")[0]
    if frame.startswith("preflight-"): group=frame.rsplit("-",1)[1]
    if frame.startswith("empty-"): group=frame.rsplit("-",1)[1]
    if frame=="reader-controls":return "native-s02-reader/eink/reader-eink.png"
    if group=="pdf":return "native-s02-reader/eink/reader-eink.png"
    if group=="epub":return "native-s024-epub/eink/epub-corpus-candle.png"
    if group=="document":return "native-s026-library/eink/library-details-eink.png"
    if group in ("library","collection","collections"):return "native-s026-library/eink/library-populated-eink.png"
    if group in ("note","notebook"):group="notes"
    if group in ("exam","flashcard","flashcards","practice","cards","questions"):group="practice"
    if group in ("planner","diagnostic"):group="tutor"
    return f"native-v1/eink/{group}-eink.png"


def review_html(evidence, contract, results):
    esc=html.escape
    blocks=[]
    for frame in contract["frames"]:
        ref="reference/docs/design/"+reference_for(frame)
        reference=f'<img src="{esc(ref)}" alt="Original approved Android Study reference">' if (evidence/ref).is_file() else '<p>See original approved design contract and workflow prototype.</p>'
        state=results.get(frame,{}).get("status","MISSING")
        actual=f'<img src="captures/{frame}.png" alt="Actual A5 X capture">' if (evidence/"captures"/(frame+".png")).is_file() else "<p>Missing actual frame</p>"
        blocks.append(f'<section><h2>{esc(frame)} — {esc(state)}</h2><div><article><h3>Original Study reference</h3>{reference}</article><article><h3>Physical Supernote candidate</h3>{actual}</article></div></section>')
    gaps="".join(f'<li><strong>{esc(g["id"]+" "+g["requirement"])}</strong> — {esc(g["outstanding"])}</li>' for g in contract["groups"])
    (evidence/"visual-review.html").write_text("""<!doctype html><html lang="en"><meta charset="utf-8"><title>R4.12 visual parity review</title><style>body{font:16px system-ui;max-width:1400px;margin:auto;padding:24px;color:#161616} section{border-top:1px solid #777;margin-top:24px} section div{display:flex;gap:24px}article{width:50%}img{max-width:100%;max-height:900px;object-fit:contain}li{margin:8px 0}</style><h1>R4.12 physical visual evidence — not design approval</h1><p>Different renderer, density and original fixture content require initial native golden approval. The original references are never overwritten. Unresolved requirements remain blocking.</p><h2>Outstanding approved design requirements</h2><ul>"""+gaps+"</ul>"+"".join(blocks)+"</html>",encoding="utf-8")


def verify_notebook_preflight(evidence, contract):
    directory=evidence/"notebook-preflight"
    receipt=load(directory/"preflight-receipt.json")
    require(receipt.get("passed") is True and receipt["serial"]==contract["serial"],"Notebook preflight did not pass")
    require(receipt["manifest_sha256"]==sha(evidence/"candidate-manifest.json") and
            receipt["host_receipt_sha256"]==sha(evidence/"host-candidate.json") and
            receipt["contract_sha256"]==sha(CONTRACT),"Notebook preflight not bound to this exact candidate")
    app=receipt["package"]
    require(app!=contract["physical_package"] and
            app==package_for_run("org.vaachak.supernote.study.readerqa.r45visualqa",app.rsplit(".",1)[-1]),
            "Notebook preflight not independently isolated")
    names={"notebook.instrumentation.log","visual-test-app.apk","visual-test-instrumentation.apk",
           "captures/notebook-native-tools.png","captures/notebook-native-tools.json"}
    require(set(receipt["files"])==names and all(sha(directory/n)==h for n,h in receipt["files"].items()),
            "Notebook preflight evidence mismatch")
    actual_tests((directory/"notebook.instrumentation.log").read_text(),contract["expected_tests"]["notebook"])
    proof=check_frame(directory/"captures","notebook-native-tools",dict(contract,physical_package=app))
    require(receipt["native_recovery_actions"]==proof["native_recovery_actions"],"Notebook preflight recovery mismatch")
    return proof

def modal_preflight_cases(contract):
    methods=[name for names in contract["expected_tests"].values() for name in names]
    notebook=next(name for name in methods if name.endswith("#r44NativeNotebookControlsAndDurableBack"))
    publications=next(name for name in methods if name.endswith("#r44ReaderControlsPdfEpub"))
    return [(notebook,{"reader-controls"},"modal-notebook.instrumentation.log"),
            (publications,{"pdf-reader-controls","epub-reader-controls"},"modal-publications.instrumentation.log")]

def verify_modal_preflight(evidence,contract):
    directory=evidence/"notebook-preflight"
    prior=load(directory/"preflight-receipt.json")
    receipt=load(directory/"modal-receipt.json")
    require(receipt.get("passed") is True and prior.get("passed") is True and
            all(receipt[k]==prior[k] for k in ("serial","package","manifest_sha256","host_receipt_sha256","contract_sha256")),
            "Modal preflight not bound to accepted notebook preflight")
    require(receipt["notebook_receipt_sha256"]==sha(directory/"preflight-receipt.json"),"Notebook receipt changed")
    require(receipt["serial"]==contract["serial"] and receipt["package"]!=contract["physical_package"] and
            receipt["manifest_sha256"]==sha(evidence/"candidate-manifest.json") and
            receipt["host_receipt_sha256"]==sha(evidence/"host-candidate.json") and
            receipt["contract_sha256"]==sha(CONTRACT),"Modal preflight candidate mismatch")
    app=receipt["package"]
    require(app==package_for_run("org.vaachak.supernote.study.readerqa.r45visualqa",app.rsplit(".",1)[-1]),
            "Wrong modal preflight identity")
    cases=modal_preflight_cases(contract)
    frames={"notebook-native-tools"}|set().union(*(ids for _,ids,_ in cases))
    names={log for _,_,log in cases}|{f"captures/{frame}{ext}" for frame in frames for ext in (".json",".png")}
    require(set(receipt["files"])==names and all(sha(directory/n)==h for n,h in receipt["files"].items()),
            "Modal preflight evidence mismatch")
    require({p.name for p in (directory/"captures").iterdir()}=={f"{frame}{ext}" for frame in frames for ext in (".json",".png")},
            "Unexpected modal preflight capture inventory")
    for method,ids,log in cases:
        actual_tests((directory/log).read_text(),[method])
        for frame in ids:check_frame(directory/"captures",frame,dict(contract,physical_package=app))

def run(evidence, golden):
    c=load(CONTRACT);assert_contract(c)
    require(c["serial"] == device_serial(), "Wrong local QA device")
    errors=[];test_results={}
    try:
        host_identity=load(evidence/"host-candidate.json")
        c=dict(c,physical_package=package_for_run(c["physical_package"],host_identity["qa_run_id"]))
    except (ValueError,KeyError,TypeError,OSError) as e:
        errors.append("QA run identity: "+str(e))
    for group,names in c["expected_tests"].items():
        try:
            test_results[group], failures=scenario_results((evidence/(group+".instrumentation.log")).read_text(),names)
            errors.extend(f"{group}: {e}" for e in failures)
        except (ValueError,OSError) as e:
            errors.append(f"{group}: {e}")
            test_results[group]={name:{"status":"MISSING","starts":0,"terminal_codes":[]} for name in names}
    path=evidence/"captures"
    expected={x+ext for x in c["frames"] for ext in (".png",".json")}
    present={p.name for p in path.iterdir()} if path.is_dir() else set()
    if present!=expected:errors.append("Capture inventory mismatch: "+str(sorted(present^expected)))
    results={};previews={}
    for frame in c["frames"]:
        try:
            previews[frame]=check_frame(path,frame,c)
            results[frame]={"status":"CAPTURED_NOT_APPROVED","native_recovery_actions":previews[frame]["native_recovery_actions"]}
        except (ValueError,KeyError,TypeError,OSError) as e:
            errors.append(frame+": "+str(e));results[frame]={"status":"FAIL","message":str(e)}
    try: distinct_frames(previews)
    except ValueError as e: errors.append(str(e))
    receipt_path=evidence/"capture-receipt.json"
    try:
        receipt=load(receipt_path)
        require(receipt["contract_sha256"]==sha(CONTRACT),"Wrong capture contract identity")
        require(receipt["serial"]==c["serial"] and receipt["package"]==c["physical_package"],"Wrong capture device/package")
        require(set(receipt["files"])=={f"captures/{x}" for x in expected}|{"empty.instrumentation.log","workflow.instrumentation.log","notebook.instrumentation.log","visual-test-app.apk","visual-test-instrumentation.apk","physical-coverage.json","host-candidate.json","candidate-manifest.json","notebook-preflight/preflight-receipt.json","notebook-preflight/modal-receipt.json"},
                "Incomplete capture receipt")
        require(all(sha(evidence/n)==digest for n,digest in receipt["files"].items()),"Capture receipt mismatch")
        physical=load(evidence/"physical-coverage.json")
        for row,covered,total in ((physical["changed_lines"],701,755),(physical["r4_changed_lines"],445,456),(physical["changed_lines"],705,759),(physical["r4_changed_lines"],449,460)):
            require(row["covered"]>=covered and row["covered"]*total>=covered*(row["covered"]+row["missed"]),"R4.2 physical floor regressed")
        require(physical["passed"] and not physical["gate_failures"],"No accepted independent physical coverage")
        repair=physical["r431_changed_lines"]
        require(repair["covered"]>0 and 5*repair["covered"]>=4*(repair["covered"]+repair["missed"]) and repair["files"]
                and all(row["source_matched"] for row in repair["files"]),"R4.3.1 physical changed-line gate failed")
        r44=physical["r44_changed_lines"]
        require(r44["covered"]>0 and 5*r44["covered"]>=4*(r44["covered"]+r44["missed"]) and r44["files"]
                and all(row["source_matched"] for row in r44["files"]), "R4.4 physical changed-line gate failed")
        r442=physical["r442_changed_lines"]
        require(r442["covered"]>0 and 5*r442["covered"]>=4*(r442["covered"]+r442["missed"]) and r442["files"]
                and all(row["source_matched"] for row in r442["files"]), "R4.4.2 physical changed-line gate failed")
        home=next((x for x in repair["files"] if x.get("path","").endswith("/StudyHomeActivity.kt")),None)
        require(home and set(c["password_repair_lines"])<=set(home["covered"]),"Password repair lines were not executed on device")
        require(set(physical["historical_retained"])=={"r4","r431","r44","r442"},"Missing historical retained line gates")
        for scope in [physical["r46_changed"],physical["r48_changed"],physical["r49_changed"],physical["r410_changed"],physical["r411_changed"],physical["r412_changed"],physical["r414_changed"],*physical["historical_retained"].values()]:
            require(scope["covered"]>0 and 5*scope["covered"]>=4*(scope["covered"]+scope["missed"]) and scope["files"] and all(row["source_matched"] for row in scope["files"]),"R4.6 source gate failed")
        host=load(evidence/"host-candidate.json")
        require(host["manifest_sha256"]==sha(evidence/"candidate-manifest.json"),"Wrong host candidate identity")
        reference=evidence/"reference"
        require(sha(reference/"SOURCE_INVENTORY.json")==c["original_reference_inventory_sha256"],"Original design inventory mismatch")
        original=load(reference/"SOURCE_INVENTORY.json")
        require(original["commit"]=="25c3b36ed014c682a748b239184a18221e38dc24","Wrong approved reference revision")
        for item in original["files"]:
            ref_path=Path(item["path"])
            require(not ref_path.is_absolute() and ".." not in ref_path.parts and sha(reference/ref_path)==item["sha256"],"Original reference changed: "+str(ref_path))
    except (ValueError,KeyError,TypeError,OSError) as e:errors.append("Provenance: "+str(e))
    try: verify_notebook_preflight(evidence,c)
    except (ValueError,KeyError,TypeError,OSError) as e: errors.append("Notebook preflight: "+str(e))
    try: verify_modal_preflight(evidence,c)
    except (ValueError,KeyError,TypeError,OSError) as e: errors.append("Modal preflight: "+str(e))
    if not errors:
        save(evidence/"golden-proposal.json",{"status":"PENDING_OWNER_APPROVAL","contract_sha256":sha(CONTRACT),
             "capture_receipt_sha256":sha(receipt_path),"frames":previews})
    capture_passed=not errors and len(previews)==len(c["frames"])
    if golden:
        try:
            approval=load(golden/"approval.json")
            require(approval["status"]=="OWNER_APPROVED" and approval["contract_sha256"]==sha(CONTRACT)
                    and isinstance(approval["owner_approval"],str) and approval["owner_approval"].strip(),"Golden not explicitly approved for exact contract")
            if c["contract_id"] in {"SN-V2-D07-ASSURANCE-R4.11","SN-V2-D07-ASSURANCE-R4.12"}:
                require_review_decisions(approval,c)
            require(re.fullmatch("[0-9a-f]{64}",approval["approved_capture_receipt_sha256"]),"Missing reviewed capture receipt identity")
            require(sha(golden/"capture-receipt.json")==approval["approved_capture_receipt_sha256"],"Golden approval is not tied to its reviewed capture receipt")
            approved_receipt=load(golden/"capture-receipt.json")
            require(approved_receipt["contract_sha256"]==sha(CONTRACT),"Golden receipt contract mismatch")
            require(approved_receipt["serial"]==c["serial"] and approved_receipt["package"]!=c["physical_package"],
                    "Golden comparison needs a fresh isolated run on the same Supernote")
            require(set(approval["frames"])==set(c["frames"]),"Golden inventory mismatch")
            for frame in c["frames"]:
                if frame not in previews:continue
                try:
                    info=approval["frames"][frame];gp=golden/(frame+".png");gm=golden/(frame+".json")
                    require(sha(gp)==info["png_sha256"]==approved_receipt["files"]["captures/"+frame+".png"] and
                            sha(gm)==info["metadata_sha256"]==approved_receipt["files"]["captures/"+frame+".json"],"Golden bytes not approved")
                    g=load(gm)
                    require(g["package"]==approved_receipt["package"] and g["id"]==frame,"Golden frame origin mismatch")
                    require(info.get("masks",[])==[],"R4.12 requires unmasked native comparisons")
                    require({k:g[k] for k in GEOMETRY}==previews[frame]["geometry"],"Golden device/geometry mismatch")
                    diff=compare(gp.read_bytes(),(path/(frame+".png")).read_bytes(),info.get("masks",[]))
                    results[frame]={"status":"PASS" if diff["different_pixels"]==0 else "FAIL","pixel_comparison":diff}
                    if diff["different_pixels"]:errors.append(frame+": unmasked screenshot differs")
                except (ValueError,OSError,KeyError,TypeError) as e:
                    results[frame]={"status":"FAIL","message":str(e)};errors.append(frame+": "+str(e))
        except (ValueError,OSError,KeyError,TypeError) as e:errors.append("Golden baseline: "+str(e))
    groups=[{"id":g["id"],"requirement":g["requirement"],"status":"OPEN",
             "captured":sum(f in previews for f in g["frames"]),"required_frames":len(g["frames"]),
             "outstanding":g["outstanding"]} for g in c["groups"]]
    report={"contract":c["contract_id"],"tests":test_results,"frames":results,"groups":groups,
            "automated_capture_passed":capture_passed,
            "golden_comparison_passed":bool(golden) and not errors and all(r["status"]=="PASS" for r in results.values()),
            "parity_passed":False,"native_recovery_frames":[name for name,row in previews.items() if row["native_recovery_actions"]], "blocking_errors":errors,"requires_new_native_golden_approval":not bool(golden)}
    save(evidence/"visual-qualification.json",report)
    review_html(evidence,c,results)
    print("===== AUTOMATED VISUAL QUALIFICATION SUMMARY =====")
    outcomes=[row["status"] for tests in test_results.values() for row in tests.values()]
    print("Actual visual-run tests:",outcomes.count("PASS"),"/",sum(map(len,c["expected_tests"].values())),"passed;",
          outcomes.count("FAIL"),"failed;",outcomes.count("SKIPPED"),"skipped;",
          outcomes.count("MISSING"),"missing;",outcomes.count("INVALID"),"invalid")
    print("Valid captured frames:",len(previews),"/",len(c["frames"]))
    print("Approved pixel comparisons:",sum(v["status"]=="PASS" for v in results.values()),"/",len(c["frames"]))
    print("Design requirement groups still open:",len(groups),"/ 27 (not waived by coverage or screenshots)")
    for e in errors:print("FAIL:",e)
    print("Evidence:",evidence)
    if errors:return 1
    print("PASS: actual execution and capture inventory; no design parity approval implied")
    print("REVIEW REQUIRED: initial native golden approval and unresolved design/hardware requirements")
    return 2


if __name__=="__main__":
    p=argparse.ArgumentParser()
    p.add_argument("evidence",type=Path);p.add_argument("--golden",type=Path)
    args=p.parse_args()
    sys.exit(run(args.evidence,args.golden))
