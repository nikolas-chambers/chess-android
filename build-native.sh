#!/bin/bash
# Cross-compile QuantumKnight (submodule, unmodified) into
# app/src/main/jniLibs/arm64-v8a/libquantumknight.so
#
# Why not AGP/CMake: the stable NDK (28.2) ships an x86_64-host toolchain
# (prebuilt/linux-x86_64) that cannot run on this ARM64 host. The host
# clang++ (native ARM64) can target Android fine using the NDK sysroot,
# which is architecture-independent data. On an x86_64 host with a normal
# NDK setup, prefer the CMake path in app/src/main/cpp/CMakeLists.txt.
set -euo pipefail
cd "$(dirname "$0")"

ANDROID_HOME="${ANDROID_HOME:-$HOME/android-sdk}"
NDK="${ANDROID_HOME}/ndk/28.2.13676358"
SYSROOT="${NDK}/toolchains/llvm/prebuilt/linux-x86_64/sysroot"
CXX="${CXX:-clang++}"

OUT="app/src/main/jniLibs/arm64-v8a/libquantumknight.so"
mkdir -p "$(dirname "$OUT")"

"$CXX" \
  --target=aarch64-linux-android24 \
  --sysroot="$SYSROOT" \
  -stdlib=libc++ \
  -std=c++17 -O2 -fPIC \
  -Dmain=qk_engine_unused_main \
  -Iapp/src/main/cpp/shim_include \
  -I"$SYSROOT/usr/include" \
  -shared -o "$OUT" \
  quantum-knight/chess.cpp \
  app/src/main/cpp/quantumknight_jni.cpp \
  -static-libstdc++ \
  --rtlib=compiler-rt \
  -resource-dir="$NDK/toolchains/llvm/prebuilt/linux-x86_64/lib/clang/19" \
  -llog

strip "$OUT" 2>/dev/null || true
echo "built $OUT"
python3 -c "
import pathlib,struct
b=pathlib.Path('$OUT').read_bytes()[:22]
assert b[:4]==b'\x7fELF', 'not ELF'
machine=struct.unpack('<H', b[18:20])[0]
print(f'ELF machine={machine} (183 = AArch64)')
assert machine==183
"
