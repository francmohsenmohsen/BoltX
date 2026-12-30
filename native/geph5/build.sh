#!/usr/bin/env bash
# native/geph5/build.sh — Geph5's official client (github.com/geph-official/geph5, geph5-client MPL-2.0,
# libraries ISC) built unmodified from a pinned commit:
#   app/src/main/jniLibs/arm64-v8a/libgeph5.so   aarch64-linux-android (NDK, bionic resolver), shipped
#   .natives/geph5-host/geph5-client             x86_64 host build of the same source, CI smoke test only
# Vendored OpenSSL (native-tls "vendored") is built by openssl-src with the NDK clang.
set -euo pipefail
cd "$(dirname "$0")/../.."
ROOT="$PWD"
COMMIT=36d4053f051e3a3d9f462e387f8d879ced88cb2a
API=29
NDK="${ANDROID_NDK_HOME:-${ANDROID_NDK_LATEST_HOME:-}}"
[ -n "$NDK" ] || { echo "ANDROID_NDK_HOME not set" >&2; exit 1; }
TC="$NDK/toolchains/llvm/prebuilt/linux-x86_64/bin"
W="$ROOT/.natives/geph5"
if [ ! -d "$W/.git" ] || [ "$(git -C "$W" rev-parse HEAD 2>/dev/null)" != "$COMMIT" ]; then
  rm -rf "$W"; git init -q "$W"
  git -C "$W" fetch -q --depth 1 https://github.com/geph-official/geph5 "$COMMIT"
  git -C "$W" checkout -q FETCH_HEAD
fi
rustup toolchain install stable --profile minimal --target aarch64-linux-android >/dev/null
cd "$W"
(
  export ANDROID_NDK_HOME="$NDK" ANDROID_NDK_ROOT="$NDK" PATH="$TC:$PATH"
  export CC_aarch64_linux_android="$TC/aarch64-linux-android$API-clang"
  export CXX_aarch64_linux_android="$TC/aarch64-linux-android$API-clang++"
  export AR_aarch64_linux_android="$TC/llvm-ar" RANLIB_aarch64_linux_android="$TC/llvm-ranlib"
  export CARGO_TARGET_AARCH64_LINUX_ANDROID_LINKER="$TC/aarch64-linux-android$API-clang"
  export CARGO_TARGET_AARCH64_LINUX_ANDROID_RUSTFLAGS="-C link-arg=-Wl,-z,max-page-size=16384"
  cargo +stable build --locked --release --target aarch64-linux-android -p geph5-client --bin geph5-client
)
mkdir -p "$ROOT/app/src/main/jniLibs/arm64-v8a"
"$TC/llvm-strip" -o "$ROOT/app/src/main/jniLibs/arm64-v8a/libgeph5.so" target/aarch64-linux-android/release/geph5-client
cargo +stable build --locked --release -p geph5-client --bin geph5-client
mkdir -p "$ROOT/.natives/geph5-host"
cp target/release/geph5-client "$ROOT/.natives/geph5-host/geph5-client"
file "$ROOT/app/src/main/jniLibs/arm64-v8a/libgeph5.so" "$ROOT/.natives/geph5-host/geph5-client" || true
