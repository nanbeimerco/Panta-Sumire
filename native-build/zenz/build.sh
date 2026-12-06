#!/bin/bash
# Builds libzenz.so (arm64-v8a) with the Android SDK's CMake and NDK on this machine.
set -euo pipefail
HERE="$(cd "$(dirname "$0")" && pwd)"
SDK="${ANDROID_SDK_ROOT:-${ANDROID_HOME:-$HOME/AppData/Local/Android/Sdk}}"
NDK="$SDK/ndk/29.0.14206865"
CMAKE="$SDK/cmake/3.22.1/bin"
BUILD="$HERE/build"
"$CMAKE/cmake.exe" -S "$HERE" -B "$BUILD" -G Ninja \
  -DCMAKE_MAKE_PROGRAM="$CMAKE/ninja.exe" \
  -DCMAKE_TOOLCHAIN_FILE="$NDK/build/cmake/android.toolchain.cmake" \
  -DANDROID_ABI=arm64-v8a -DANDROID_PLATFORM=android-26 -DANDROID_STL=c++_static \
  -DCMAKE_BUILD_TYPE=Release \
  -DGGML_CPU_ARM_ARCH=armv8.2-a+dotprod+i8mm+fp16
"$CMAKE/cmake.exe" --build "$BUILD" --target zenz -j 8
cp "$BUILD/libzenz.so" "$HERE/libzenz.so"
ls -la "$HERE/libzenz.so"
