#!/usr/bin/env bash
# Builds the Rust core for Android and generates the Kotlin bindings.
# Needs: rustup targets (aarch64-linux-android armv7-linux-androideabi x86_64-linux-android),
#        cargo-ndk, ANDROID_NDK_HOME, and a checkout of gelenmedya/rustyfiles in ./upstream.
set -euo pipefail
cd "$(dirname "$0")/.."
ROOT=$(pwd)
[ -d upstream/crates/rf-core ] || { echo "clone gelenmedya/rustyfiles into ./upstream first"; exit 1; }

cd rust/rf-android
rm -rf "$ROOT/app/src/main/jniLibs" "$ROOT/app/src/main/generated"
cargo ndk --platform 26 -t arm64-v8a -t armeabi-v7a -t x86_64 -o "$ROOT/app/src/main/jniLibs" build --release --lib

# The bindings are read from the compiled library's own metadata (any ABI will do).
cargo run --release --bin uniffi-bindgen -- generate \
  --library "$ROOT/app/src/main/jniLibs/arm64-v8a/librf_android.so" \
  --language kotlin --no-format --out-dir "$ROOT/app/src/main/generated"
echo "ok: $(ls "$ROOT/app/src/main/jniLibs")"
