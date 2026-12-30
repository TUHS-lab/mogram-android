#!/usr/bin/env bash
# Собирает libmogasr.so (tinyasr + JNI) в jniLibs. Нужны ANDROID_NDK_HOME и
# цель rust aarch64-linux-android.
set -euo pipefail
cd "$(dirname "$0")/../third_party/tinyasr"
bin="$(ls -d "$ANDROID_NDK_HOME"/toolchains/llvm/prebuilt/*/bin | head -1)"
clang="$bin/aarch64-linux-android24-clang"
[ -f "$clang.cmd" ] && clang="$clang.cmd"
export CARGO_TARGET_AARCH64_LINUX_ANDROID_LINKER="$clang"
out="${CARGO_TARGET_DIR:-target}"
cargo rustc --release --lib --crate-type staticlib --target aarch64-linux-android --features c-api
dest=../../TMessagesProj/src/main/jniLibs/arm64-v8a
mkdir -p "$dest"
"$clang" -shared -fPIC -O2 -Wl,--gc-sections -Wl,-z,max-page-size=16384 -s mogasr_jni.c \
    "$out/aarch64-linux-android/release/libtinyasr.a" -o "$dest/libmogasr.so" -lm -ldl
