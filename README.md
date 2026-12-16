# Chess

Offline Android chess app playing against the QuantumKnight engine.

The engine ([quantum-knight](https://github.com/nikolas-chambers/quantum-knight),
a git submodule) is used **exactly as-is**: its single-file `chess.cpp` is
compiled unmodified into `libquantumknight.so` (`-Dmain=` rename only) with a
thin JNI shim in `app/src/main/cpp/`.

## Features

- 1 player vs engine (White or Black) — personalities Botvinnik / Tal /
  Petrosian / Smyslov, 4 difficulty levels — or 2 players on one device
- Tap or drag moves, promotion picker, legal-move dots, last-move/check
  highlights, hint arrow, captured pieces + material, eval bar, SAN move
  list, undo, flip, resign, automatic checkmate/stalemate/draw detection
- 4 classic board themes × 3 piece styles, saved as your default

The engine sits behind a `ChessEngine` interface, so other engines can be
added later without touching the UI.

## Build

```bash
export ANDROID_HOME=$HOME/android-sdk
export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-arm64

./build-native.sh          # builds libquantumknight.so (arm64-v8a)
./gradlew assembleRelease  # app/build/outputs/apk/release/
```

Requirements: JDK 21, Android SDK platform 36 + build-tools 36, minSdk 24.
On an x86_64 host with a normal NDK, use `app/src/main/cpp/CMakeLists.txt`
instead of `build-native.sh`. On ARM64 hosts, AGP's bundled aapt2 must be
patched with an ARM64 build (see `gradle.properties`).

## Layout

- `quantum-knight/` — engine submodule (unmodified)
- `app/src/main/java/com/nikc/chess/` — UI, game logic, engine interface
- `app/src/main/cpp/` — JNI shim + CMakeLists
- `build-native.sh` — cross-compiles the engine `.so` on ARM64 hosts
