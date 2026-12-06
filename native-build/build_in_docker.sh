#!/bin/bash
# Builds libmozc.so (arm64) and mozc.data for the Android keyboard inside a Linux container.
set -euxo pipefail

if ! command -v bazelisk >/dev/null; then
  apt-get update
  DEBIAN_FRONTEND=noninteractive apt-get install -y python3 pkg-config git curl unzip zip g++ gcc
  curl -L -o /usr/local/bin/bazelisk https://github.com/bazelbuild/bazelisk/releases/download/v1.25.0/bazelisk-linux-amd64
  chmod +x /usr/local/bin/bazelisk
fi

cd /work/src
[ -d third_party/ndk ] || python3 build_tools/update_deps.py

mkdir -p /out
bazelisk build --config oss_android --config release_build //android/jni:mozc.arm64
ls -laL bazel-bin/android/jni/ | head -40
if [ -d bazel-bin/android/jni/mozc.arm64 ]; then
  find -L bazel-bin/android/jni/mozc.arm64 -name '*.so' -exec cp -L {} /out/libmozc.so \;
else
  cp -L bazel-bin/android/jni/mozc.arm64 /out/libmozc.so
fi

# The dictionary data is built with host tools, so build it without the Android config.
bazelisk build --config release_build //data_manager/oss:mozc_dataset_for_oss
cp -L bazel-bin/data_manager/oss/mozc.data /out/mozc.data
ls -la /out
