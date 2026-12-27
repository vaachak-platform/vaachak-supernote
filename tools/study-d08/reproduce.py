"""Build two independent, path-remapped arm64 Android readers. No signing."""
import hashlib
import json
import os
from pathlib import Path
import platform
import subprocess as sp
import sys
import zipfile

TARGET = "aarch64-linux-android"
RUST = "1.99.1"
ROOT = Path(__file__).resolve().parents[2]
BAD = (b"/Users/", b"/home/", b"/private/var/", b"/var/folders/", b"/workspace/", b"/.cargo/", b"/.rustup/")

def require(ok, message):
    if not ok:
        raise ValueError(message)

def sha(data):
    return hashlib.sha256(data).hexdigest()

def scan(data, paths=()):
    markers = BAD + tuple(str(p).encode() for p in paths if len(str(p)) > 4)
    for token in markers:
        require(token not in data and token.decode().encode("utf-16le") not in data, "Local build path detected")

def scan_apk(path, serial=None):
    with zipfile.ZipFile(path) as apk:
        require(len(set(apk.namelist())) == len(apk.namelist()) and apk.testzip() is None, "Invalid APK")
        for item in apk.infolist():
            payload = apk.read(item)
            scan(payload, [Path.home(), ROOT] + ([serial] if serial else []))
    if serial:
        scan(path.read_bytes(), [serial])

def checked(first, second, paths):
    for data in (first, second):
        require(len(data) > 100000 and data[:6] == b"\x7fELF\x02\x01" and data[18:20] == b"\xb7\x00",
                "Missing arm64 reader")
        scan(data, paths)
    require(first == second, "Native bytes differ between independent builds")
    return sha(first)

def build(output):
    output=output.resolve()
    output.mkdir(parents=True,exist_ok=False)
    sdk=Path(os.environ.get("ANDROID_HOME") or os.environ.get("ANDROID_SDK_ROOT") or Path.home()/"Library/Android/sdk")
    mac=platform.system()=="Darwin"
    ndk="28.2.13676358" if mac else "27.2.12479018"
    host="darwin-x86_64" if mac else "linux-x86_64"
    tc=sdk/"ndk"/ndk/"toolchains/llvm/prebuilt"/host/"bin"
    cc=tc/"aarch64-linux-android27-clang"
    require(cc.is_file() and (tc/"llvm-ar").is_file(), "Missing NDK "+ndk+" for "+host)
    project=ROOT/"study-reader"
    home=Path.home()
    rustc=sp.check_output(["rustc","+"+RUST,"-Vv"],cwd=project,text=True)
    require(rustc.startswith("rustc "+RUST+" "), "Unexpected rustc")
    cargo=Path(os.environ.get("CARGO_HOME",home/".cargo")).resolve()
    rustup=Path(os.environ.get("RUSTUP_HOME",home/".rustup")).resolve()
    binaries=[]
    for name in ("A","B"):
        base=output/name
        target=base/"target"
        base.mkdir()
        env=os.environ.copy()
        for key in ("RUSTFLAGS","RUSTC_WRAPPER","RUSTC_WORKSPACE_WRAPPER","RUSTC","CARGO_BUILD_RUSTFLAGS",
                    "CARGO_TARGET_AARCH64_LINUX_ANDROID_RUSTFLAGS","CFLAGS","CXXFLAGS","CARGO_ENCODED_RUSTFLAGS"):
            env.pop(key,None)
        # Rust takes the last matching mapping. More specific roots follow home.
        mappings=[(home,"/build/user"),(ROOT,"/src/study"),(cargo,"/deps/cargo"),(rustup,"/deps/rust"),
                  (sdk,"/deps/android"),(base,"/build/out"),(target,"/build/target")]
        flags=["--remap-path-prefix="+str(p)+"="+dest for p,dest in mappings]
        env.update(CARGO_TARGET_DIR=str(target), CARGO_INCREMENTAL="0", SOURCE_DATE_EPOCH="1704067200",
                   CARGO_ENCODED_RUSTFLAGS="\x1f".join(flags), RUSTUP_TOOLCHAIN=RUST,
                   CC_aarch64_linux_android=str(cc), CXX_aarch64_linux_android=str(cc)+"++",
                   AR_aarch64_linux_android=str(tc/"llvm-ar"), CARGO_TARGET_AARCH64_LINUX_ANDROID_LINKER=str(cc))
        # Map native compiler paths too. Use the target-specific cc-rs variables only.
        require(not any(" " in str(p) for p,_ in mappings), "C/C++ path mapping requires roots without spaces")
        cflags=" ".join("-ffile-prefix-map="+str(p)+"="+dest for p,dest in reversed(mappings))
        env["CFLAGS_aarch64_linux_android"]=env["CXXFLAGS_aarch64_linux_android"]=cflags
        print("Building clean native reader",name,flush=True)
        command=["cargo","+"+RUST,"build","--locked","--release","-p","reader-core","--features","jni-bridge","--target",TARGET]
        if name=="B":
            command.append("--offline")
        sp.run(command,cwd=project,env=env,check=True)
        data=(target/TARGET/"release/libreader.so").read_bytes()
        (base/"libreader.so").write_bytes(data)
        binaries.append(data)
    digest=checked(*binaries,[ROOT,home,cargo,rustup,output,sdk])
    (output/"native.json").write_text(json.dumps(dict(target=TARGET,api=27,ndk=ndk,rustc=rustc,
        builds=[sha(b) for b in binaries],sha256=digest,identical=True),indent=2)+"\n")
    print("Two byte-identical native readers",digest)

if __name__=="__main__":
    if len(sys.argv)==3 and sys.argv[1]=="apk":
        scan_apk(Path(sys.argv[2]))
    elif len(sys.argv)==2:
        build(Path(sys.argv[1]))
    else:
        raise SystemExit("Expected fresh build directory or apk PATH")
