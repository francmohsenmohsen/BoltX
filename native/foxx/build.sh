#!/usr/bin/env bash
# native/foxx/build.sh — Foxx core: the Arman VPN core (github.com/armanlife/arman-vpn-client, core/, GPL-3.0)
# at a pinned commit, with BoltX's headless launcher (native/foxx/main.go) copied in as cmd/boltxfoxx so the
# core's go.mod applies. Built GOOS=android (cgo, NDK clang) as the executable libfoxx.so (arm64).
set -euo pipefail
cd "$(dirname "$0")/../.."
ROOT="$PWD"
COMMIT=dd90ff99e4e2aa3006154ef12a37e58cc0629689
NDK="${ANDROID_NDK_HOME:-${ANDROID_NDK_LATEST_HOME:-}}"
TC="$NDK/toolchains/llvm/prebuilt/linux-x86_64/bin"
W="$ROOT/.natives/arman"
if [ ! -d "$W/.git" ] || [ "$(git -C "$W" rev-parse HEAD 2>/dev/null)" != "$COMMIT" ]; then
  rm -rf "$W"; git init -q "$W"
  git -C "$W" fetch -q --depth 1 https://github.com/armanlife/arman-vpn-client "$COMMIT"
  git -C "$W" checkout -q FETCH_HEAD
fi
mkdir -p "$W/core/cmd/boltxfoxx" && cp "$ROOT/native/foxx/main.go" "$W/core/cmd/boltxfoxx/main.go"
export GOTOOLCHAIN=local GOFLAGS=-mod=mod CGO_ENABLED=1 GOOS=android GOARCH=arm64
export CC="$TC/aarch64-linux-android29-clang" CXX="$TC/aarch64-linux-android29-clang++"
mkdir -p "$ROOT/app/src/main/jniLibs/arm64-v8a"
( cd "$W/core" && go build -trimpath -ldflags="-s -w -checklinkname=0 -extldflags=-Wl,-z,max-page-size=16384,-z,common-page-size=16384" \
    -o "$ROOT/app/src/main/jniLibs/arm64-v8a/libfoxx.so" ./cmd/boltxfoxx )
# Host build of the same launcher for the CI smoke test (linux/amd64; the core/mobile Android files are skipped).
mkdir -p "$ROOT/.natives/foxx-host"
( cd "$W/core" && GOOS=linux GOARCH=amd64 CGO_ENABLED=1 CC=gcc CXX=g++ go build -trimpath -o "$ROOT/.natives/foxx-host/foxx" ./cmd/boltxfoxx )
