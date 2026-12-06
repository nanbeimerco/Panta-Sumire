#!/bin/bash
# Rebuilds libmozkey.so in the mozkey-build container, repackages PixelBoard Mozkey and installs it.
set -euo pipefail
export MSYS_NO_PATHCONV=1
HERE="$(cd "$(dirname "$0")" && pwd -W)"
JNI="$HERE/../../mozkey-main/mozkey-main/src/android/jni"
docker cp "$JNI/mozcjni.cc" mozkey-build:/work/src/android/jni/mozcjni.cc
docker cp "$JNI/BUILD.bazel" mozkey-build:/work/src/android/jni/BUILD.bazel
docker cp "$JNI/../../protocol/config.proto" mozkey-build:/work/src/protocol/config.proto
docker cp "$JNI/../../session/session.cc" mozkey-build:/work/src/session/session.cc
docker cp "$JNI/../../composer/composer.cc" mozkey-build:/work/src/composer/composer.cc
docker cp "$JNI/../../session/BUILD.bazel" mozkey-build:/work/src/session/BUILD.bazel
docker cp "$JNI/../../session/zenz_client_factory.cc" mozkey-build:/work/src/session/zenz_client_factory.cc
docker cp "$JNI/../../session/zenz_client_factory.h" mozkey-build:/work/src/session/zenz_client_factory.h
docker exec mozkey-build bash -c "cd /work/src && bazelisk build --config oss_android --config release_build //android/jni:mozc.arm64 2>&1 | grep -E 'error|Build completed|FAILED'; cp -L \$(find -L bazel-out -path '*arm64*' -name libmozc.so|head -1) /out/libmozc.so"
docker cp mozkey-build:/out/libmozc.so "$HERE/libmozkey.so"
bash "$HERE/build_patched.sh" 2>&1 | grep -E "error|added"
echo BUILT

