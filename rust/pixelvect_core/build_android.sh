#!/usr/bin/env bash
set -euo pipefail

# Builds libpixelvect_core.so for Android ABIs and places outputs in app/src/main/jniLibs/.
# Requirements:
#   rustup target add aarch64-linux-android armv7-linux-androideabi x86_64-linux-android
#   cargo install cargo-ndk
#   ANDROID_NDK_HOME pointing to NDK r26+

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
OUT_DIR="${SCRIPT_DIR}/../../app/src/main/jniLibs"

mkdir -p "${OUT_DIR}"

cargo ndk \
  -t arm64-v8a \
  -t armeabi-v7a \
  -t x86_64 \
  -o "${OUT_DIR}" \
  build --release --manifest-path "${SCRIPT_DIR}/Cargo.toml"

echo "Built native libraries into ${OUT_DIR}"
