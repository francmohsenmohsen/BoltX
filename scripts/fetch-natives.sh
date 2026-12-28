#!/usr/bin/env bash
# Fetches / builds pinned third-party native cores into the build tree (never committed).
#   scripts/fetch-natives.sh          -> Xray AAR + hev-socks5-tunnel JNI + usque (MASQUE) + boltx-lantern
#   scripts/fetch-natives.sh --aar    -> Xray AAR only (enough to compile / run JVM tests)
# Executables (usque, boltx-lantern) ship as lib*.so in jniLibs: Android 10+ only allows exec from the
# app's native library dir.
set -euo pipefail
cd "$(dirname "$0")/.."
ROOT="$PWD"

XRAY_TAG=v26.12.27
XRAY_SHA=b3de4fd0ba66d2d4a0cff38cb9cf3e2e4a4bafd372106be0cc04d4bf1b7826b8
HEV_VER=2.21.0
HEV_SHA=c44024187f71ddcda046e719aae4176db53838601c0b76e92457046ef56c59fc
# usque (MIT) + BoltX patch in native/usque
USQUE_COMMIT=671805cc9fd54748ace416710c886d556fb33bd0
# Lantern v11.0.1 (GPL-3.0); its go.mod pins radiance de2b85ca3838. Wrapper in native/lantern.
LANTERN_COMMIT=00623a7997d0b22aa2a34fb5a8951523eac143c9
LANTERN_TAGS=novpn,with_gvisor,with_quic,with_wireguard,with_utls,with_grpc

mkdir -p app/libs .natives
if ! echo "$XRAY_SHA  app/libs/libv2ray.aar" | sha256sum -c --status 2>/dev/null; then
  curl -fsSL -o app/libs/libv2ray.aar "https://github.com/patterniha/AndroidLibXrayLite/releases/download/$XRAY_TAG/libv2ray.aar"
  echo "$XRAY_SHA  app/libs/libv2ray.aar" | sha256sum -c
fi
[ "${1:-}" = "--aar" ] && exit 0

NDK="${ANDROID_NDK_HOME:-${ANDROID_NDK_LATEST_HOME:-}}"
[ -n "$NDK" ] || { echo "ANDROID_NDK_HOME not set" >&2; exit 1; }
TC="$NDK/toolchains/llvm/prebuilt/linux-x86_64/bin"
ABIS="arm64-v8a armeabi-v7a"

# ---- hev-socks5-tunnel (JNI) ----
if [ -f app/src/main/jniLibs/arm64-v8a/libhev-socks5-tunnel.so ] && [ -f app/src/main/jniLibs/armeabi-v7a/libhev-socks5-tunnel.so ]; then
  echo "hev-socks5-tunnel already built"
else
  curl -fsSL -o .natives/hev.tar.xz "https://github.com/heiher/hev-socks5-tunnel/releases/download/$HEV_VER/hev-socks5-tunnel-$HEV_VER.tar.xz"
  echo "$HEV_SHA  .natives/hev.tar.xz" | sha256sum -c
  rm -rf .natives/hev && mkdir -p .natives/hev && tar -xJf .natives/hev.tar.xz -C .natives/hev --strip-components=1
  ( cd .natives/hev && "$NDK/ndk-build" NDK_PROJECT_PATH=. APP_BUILD_SCRIPT=Android.mk NDK_APPLICATION_MK=Application.mk \
      "APP_ABI=arm64-v8a armeabi-v7a" APP_PLATFORM=android-29 APP_MODULES=hev-socks5-tunnel \
      NDK_LIBS_OUT=out/libs NDK_OUT=out/obj \
      "APP_CFLAGS=-O3 -DPKGNAME=app/boltx/vpn -DCLSNAME=TProxyService" \
      "APP_LDFLAGS=-Wl,--build-id=none -Wl,--hash-style=gnu" -j"$(nproc)" )
  for abi in $ABIS; do
    mkdir -p app/src/main/jniLibs/$abi
    cp .natives/hev/out/libs/$abi/libhev-socks5-tunnel.so app/src/main/jniLibs/$abi/
  done
fi

command -v go >/dev/null || { echo "go not found (needed for usque / Lantern)" >&2; exit 1; }
export GOTOOLCHAIN=local GOFLAGS=-mod=mod CGO_ENABLED=1

goenv() { # abi -> exports GOOS/GOARCH/CC/CXX
  export GOOS=android
  case "$1" in
    arm64-v8a)   export GOARCH=arm64; unset GOARM; export CC="$TC/aarch64-linux-android29-clang" CXX="$TC/aarch64-linux-android29-clang++" ;;
    armeabi-v7a) export GOARCH=arm GOARM=7; export CC="$TC/armv7a-linux-androideabi29-clang" CXX="$TC/armv7a-linux-androideabi29-clang++" ;;
  esac
}
LDX="-s -w -checklinkname=0 -extldflags=-Wl,-z,max-page-size=16384,-z,common-page-size=16384"

# ---- usque (MASQUE) ----
if [ -f app/src/main/jniLibs/arm64-v8a/libusque.so ] && [ -f app/src/main/jniLibs/armeabi-v7a/libusque.so ]; then
  echo "usque already built"
else
  rm -rf .natives/usque && git clone -q https://github.com/Diniboy1123/usque .natives/usque
  ( cd .natives/usque && git checkout -q "$USQUE_COMMIT" && git apply "$ROOT/native/usque/boltx.patch" \
      && cp "$ROOT/native/usque/api_boltx.go" api/boltx.go && cp "$ROOT/native/usque/cmd_boltx.go" cmd/boltx.go )
  for abi in $ABIS; do
    ( goenv "$abi"; cd .natives/usque && go build -trimpath -ldflags="$LDX" -o "$ROOT/app/src/main/jniLibs/$abi/libusque.so" . )
  done
fi

# ---- Lantern (radiance, headless SOCKS) ----
if [ -f app/src/main/jniLibs/arm64-v8a/libboltxlantern.so ]; then
  echo "boltx-lantern already built"
else
  rm -rf .natives/lantern && git clone -q --filter=blob:none https://github.com/getlantern/lantern .natives/lantern
  ( cd .natives/lantern && git checkout -q "$LANTERN_COMMIT" && mkdir -p cmd/boltx-lantern && cp "$ROOT/native/lantern/main.go" cmd/boltx-lantern/ )
  for abi in $ABIS; do
    if ! ( goenv "$abi"; cd .natives/lantern && \
        CGO_CFLAGS="-O2 -fstack-protector-strong" CGO_CXXFLAGS="-O2 -fstack-protector-strong" \
        CGO_LDFLAGS="-O2 -static-libstdc++ -Wl,--exclude-libs,libc++_static.a:libc++abi.a" \
        go build -tags "$LANTERN_TAGS" -trimpath -ldflags="$LDX" -o "$ROOT/app/src/main/jniLibs/$abi/libboltxlantern.so" ./cmd/boltx-lantern ); then
      [ "$abi" = "arm64-v8a" ] && { echo "Lantern build failed for arm64" >&2; exit 1; }
      echo "::warning::Lantern core did not build for $abi; that ABI ships without Lantern."
      rm -f "app/src/main/jniLibs/$abi/libboltxlantern.so"
    fi
  done
fi
ls -la app/src/main/jniLibs/*
