#!/usr/bin/env bash
# Real JVM -> C JNI -> Rust smoke on Linux; host tests do not need Android.
set -euo pipefail
ROOT=$(cd "$(dirname "$0")/.." && pwd)
cd "$ROOT/native"
export CARGO_TARGET_DIR="$ROOT/native/target"
cargo test --offline --locked --workspace
cargo clippy --offline --locked --workspace --all-targets -- -D warnings
# Host JNI link recipe is qualified by CI on Linux only.
[[ $(uname -s) == Linux ]] || { echo 'Host Rust tests complete; JVM native smoke runs on Linux CI'; exit 0; }
: "${JAVA_HOME:?Set JAVA_HOME to JDK 21}"
cargo build --offline --locked -p vaachak-ffi
TMP=$(mktemp -d)
trap 'rm -rf "$TMP"' EXIT
cc -std=c11 -O2 -fPIC -Wall -Wextra -Werror -shared \
    -I"$JAVA_HOME/include" -I"$JAVA_HOME/include/linux" \
    -Wl,--no-undefined -Wl,--exclude-libs,ALL \
    bridge/jni_bridge.c "$CARGO_TARGET_DIR/debug/libvaachak_ffi.a" \
    -lgcc_s -lutil -lrt -lpthread -lm -ldl -lc -o "$TMP/libvaachak_native.so"
"$JAVA_HOME/bin/javac" -d "$TMP" \
    "$ROOT/study-native/src/main/java/org/vaachak/supernote/nativebridge/NativeBridge.java" \
    tests/NativeBridgeSmoke.java
"$JAVA_HOME/bin/java" -Xcheck:jni -Djava.library.path="$TMP" -cp "$TMP" NativeBridgeSmoke
