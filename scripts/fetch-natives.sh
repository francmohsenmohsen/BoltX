#!/usr/bin/env bash
# Fetches / builds pinned third-party native cores into the build tree (never committed).
#   scripts/fetch-natives.sh          -> Xray AAR + hev-socks5-tunnel JNI + usque (MASQUE) + boltx-lantern + geph5 + foxx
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
# Lantern: radiance 3b8106bd (GPL-3.0), the pin Zhian's working Lantern uses; see native/lantern/build.sh.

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

# ---- Lantern (radiance, headless SOCKS): Zhian's proven build, see native/lantern/build.sh ----
if [ -f app/src/main/jniLibs/arm64-v8a/libboltxlantern.so ]; then
  echo "boltx-lantern already built"
else
  ( unset GOOS GOARCH GOARM CC CXX; LANTERN_REQUIRED=1 CI=false bash native/lantern/build.sh )
  test -f app/src/main/jniLibs/arm64-v8a/libboltxlantern.so || { echo "Lantern build failed for arm64" >&2; exit 1; }
fi
# ---- Geph5 (official client, Rust): arm64 for the APK + host build for the CI smoke test ----
if [ -f app/src/main/jniLibs/arm64-v8a/libgeph5.so ] && [ -f .natives/geph5-host/geph5-client ]; then
  echo "geph5 already built"
else
  ( unset GOOS GOARCH GOARM CC CXX; bash native/geph5/build.sh )
fi
# ---- Foxx (Arman VPN core, Go): arm64 for the APK + host build for the CI smoke test ----
if [ -f app/src/main/jniLibs/arm64-v8a/libfoxx.so ] && [ -f .natives/foxx-host/foxx ]; then
  echo "foxx already built"
else
  ( unset GOOS GOARCH GOARM CC CXX; bash native/foxx/build.sh )
fi
# ---- Foxx's WARP engine: Aether (AGPL-3.0) as built without Tor/Psiphon by arman-org/Aether for the Arman core,
#      the same pinned release and SHA-256 the Arman app ships; the Foxx core runs it as libaether.so ----
AETHER_URL="https://github.com/arman-org/Aether/releases/download/arman-v2.5.0-1/aether-android-arm64-v8a.tar.gz"
AETHER_SHA="376b27f4eff616f312827bd848e314033355d37e51b0d71e20a0d7296ff3067d"
if [ -f app/src/main/jniLibs/arm64-v8a/libaether.so ]; then
  echo "aether already fetched"
else
  T="$(mktemp -d)"
  curl -fsSL --retry 3 -o "$T/a.tgz" "$AETHER_URL"
  echo "$AETHER_SHA  $T/a.tgz" | sha256sum -c - || { echo "aether: checksum mismatch" >&2; exit 1; }
  tar -xzf "$T/a.tgz" -C "$T" aether
  install -D -m 0755 "$T/aether" app/src/main/jniLibs/arm64-v8a/libaether.so
  rm -rf "$T"
fi
# The same release's Linux build of Aether for the host smoke tests (BoltX's «اتر» core command lines, and the
# Foxx core's side WARP). Pinned by the release's SHA256SUMS.txt.
case "$(uname -m)" in
  aarch64|arm64) AH_ASSET=aether-linux-arm64.tar.gz; AH_SHA=b6802d6429ed3308ded62b2f1c5dfca53a48c320522377745dc30be52cd076d1 ;;
  *) AH_ASSET=aether-linux-x86_64.tar.gz; AH_SHA=82538f20dd289c653dd25866d0f0a6e5bf188f577fec0b1e43ae51fd13a492b0 ;;
esac
if [ -x .natives/aether-host/aether ]; then
  echo "aether host already fetched"
else
  T="$(mktemp -d)"
  if curl -fsSL --retry 3 -o "$T/h.tgz" "https://github.com/arman-org/Aether/releases/download/arman-v2.5.0-1/$AH_ASSET" &&
     echo "$AH_SHA  $T/h.tgz" | sha256sum -c -; then
    mkdir -p .natives/aether-host && tar -xzf "$T/h.tgz" -C "$T" aether && install -m 0755 "$T/aether" .natives/aether-host/aether
  else
    echo "aether host build: download or checksum failed" >&2; exit 1
  fi
  rm -rf "$T"
fi
ls -la app/src/main/jniLibs/*
