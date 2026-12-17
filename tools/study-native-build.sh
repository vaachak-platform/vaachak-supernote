#!/usr/bin/env bash
# Produces one arm64-v8a JNI library at API 27. Does not install anything.
set -euo pipefail
ROOT=$(cd "$(dirname "$0")/.." && pwd)
NDK_VERSION=27.2.12479018
SDK=${ANDROID_SDK_ROOT:-${ANDROID_HOME:-}}
if [[ -z "$SDK" && -d "$HOME/Library/Android/sdk" ]]; then SDK="$HOME/Library/Android/sdk"; fi
: "${SDK:?Set ANDROID_SDK_ROOT to the Android SDK}"
NDK="$SDK/ndk/$NDK_VERSION"
case "$(uname -s)" in
    Linux) HOST=linux-x86_64 ;;
    Darwin) HOST=darwin-x86_64 ;;
    *) echo "Unsupported build host" >&2; exit 1 ;;
esac
CC="$NDK/toolchains/llvm/prebuilt/$HOST/bin/aarch64-linux-android27-clang"
[[ -x "$CC" ]] || { echo "Install NDK $NDK_VERSION with sdkmanager" >&2; exit 1; }
OUT=${1:-"$ROOT/study-native/build/generated/jniLibs"}
mkdir -p "$OUT/arm64-v8a"
OUT=$(cd "$OUT" && pwd)
export CARGO_TARGET_DIR="$ROOT/native/target"
export CARGO_TARGET_AARCH64_LINUX_ANDROID_LINKER="$CC"
cd "$ROOT/native"
cargo build --offline --locked --release --target aarch64-linux-android -p vaachak-ffi
TMP=$(mktemp -d "$OUT/arm64-v8a/.build.XXXXXX")
trap 'rm -rf "$TMP"' EXIT
"$CC" -std=c11 -O2 -fPIC -Wall -Wextra -Werror -shared \
    -Wl,--no-undefined -Wl,--exclude-libs,ALL -Wl,-z,max-page-size=16384 \
    -Wl,-z,relro,-z,now -Wl,-soname,libvaachak_native.so \
    bridge/jni_bridge.c "$CARGO_TARGET_DIR/aarch64-linux-android/release/libvaachak_ffi.a" \
    -ldl -llog -lunwind -lm -latomic -o "$TMP/libvaachak_native.so"
"$NDK/toolchains/llvm/prebuilt/$HOST/bin/llvm-strip" --strip-unneeded "$TMP/libvaachak_native.so"
"$NDK/toolchains/llvm/prebuilt/$HOST/bin/llvm-readelf" -W -h -d --dyn-syms "$TMP/libvaachak_native.so" > "$TMP/elf.txt"
grep -q 'AArch64' "$TMP/elf.txt"
for method in contractVersion pageBytes validateStroke; do
    grep -q "Java_org_vaachak_supernote_nativebridge_NativeBridge_$method" "$TMP/elf.txt"
done
mv "$TMP/libvaachak_native.so" "$OUT/arm64-v8a/"
echo 'PASS: arm64-v8a API 27 compiler target; library staged (runtime not qualified)'
