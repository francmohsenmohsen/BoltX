#!/usr/bin/env bash
# Fetches pinned third-party native cores into the build tree (never committed).
#   scripts/fetch-natives.sh          -> Xray AAR + hev-socks5-tunnel JNI (.so via ndk-build)
#   scripts/fetch-natives.sh --aar    -> Xray AAR only (enough to compile / run JVM tests)
set -euo pipefail
cd "$(dirname "$0")/.."

XRAY_TAG=v26.12.27
XRAY_SHA=b3de4fd0ba66d2d4a0cff38cb9cf3e2e4a4bafd372106be0cc04d4bf1b7826b8
HEV_VER=2.21.0
HEV_SHA=c44024187f71ddcda046e719aae4176db53838601c0b76e92457046ef56c59fc

mkdir -p app/libs .natives
if ! echo "$XRAY_SHA  app/libs/libv2ray.aar" | sha256sum -c --status 2>/dev/null; then
  curl -fsSL -o app/libs/libv2ray.aar "https://github.com/patterniha/AndroidLibXrayLite/releases/download/$XRAY_TAG/libv2ray.aar"
  echo "$XRAY_SHA  app/libs/libv2ray.aar" | sha256sum -c
fi
[ "${1:-}" = "--aar" ] && exit 0

if [ -f app/src/main/jniLibs/arm64-v8a/libhev-socks5-tunnel.so ] && [ -f app/src/main/jniLibs/armeabi-v7a/libhev-socks5-tunnel.so ]; then
  echo "hev-socks5-tunnel already built"; exit 0
fi
NDK="${ANDROID_NDK_HOME:-${ANDROID_NDK_LATEST_HOME:-}}"
[ -n "$NDK" ] || { echo "ANDROID_NDK_HOME not set" >&2; exit 1; }
curl -fsSL -o .natives/hev.tar.xz "https://github.com/heiher/hev-socks5-tunnel/releases/download/$HEV_VER/hev-socks5-tunnel-$HEV_VER.tar.xz"
echo "$HEV_SHA  .natives/hev.tar.xz" | sha256sum -c
rm -rf .natives/hev && mkdir -p .natives/hev && tar -xJf .natives/hev.tar.xz -C .natives/hev --strip-components=1
( cd .natives/hev && "$NDK/ndk-build" NDK_PROJECT_PATH=. APP_BUILD_SCRIPT=Android.mk NDK_APPLICATION_MK=Application.mk \
    "APP_ABI=arm64-v8a armeabi-v7a" APP_PLATFORM=android-29 APP_MODULES=hev-socks5-tunnel \
    NDK_LIBS_OUT=out/libs NDK_OUT=out/obj \
    "APP_CFLAGS=-O3 -DPKGNAME=app/boltx/vpn -DCLSNAME=TProxyService" \
    "APP_LDFLAGS=-Wl,--build-id=none -Wl,--hash-style=gnu" -j"$(nproc)" )
for abi in arm64-v8a armeabi-v7a; do
  mkdir -p app/src/main/jniLibs/$abi
  cp .natives/hev/out/libs/$abi/libhev-socks5-tunnel.so app/src/main/jniLibs/$abi/
done
ls -la app/src/main/jniLibs/*
