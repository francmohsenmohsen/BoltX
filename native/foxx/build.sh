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
# BoltX never solves bot checks for the user: the core's automatic Fastly challenge answering (proof-of-work,
# private access token, client metrics) is switched off. On HTTP 406 the core's own alternate route (relay / WARP
# upstream) is still tried; otherwise sign-in reports the bot check, and only an image CAPTCHA that a person
# answers in the core's panel can pass it.
F="$W/core/internal/fxa/challenge.go"
if ! grep -q 'boltxNoAutoChallenge' "$F"; then
  perl -0pi -e 's/func solveFastlyChallenge\(ctx context.Context\) error \{\n/func solveFastlyChallenge(ctx context.Context) error {\n\tif boltxNoAutoChallenge {\n\t\treturn fmt.Errorf("Fastly bot check (HTTP 406): BoltX does not solve it automatically; try again later, through WARP mode or your relay")\n\t}\n/' "$F"
  printf '\n// boltxNoAutoChallenge: set by BoltX\x27s build (no automatic bot-check solving).\nvar boltxNoAutoChallenge = true\n' >> "$F"
fi
grep -q 'if boltxNoAutoChallenge' "$F" || { echo "Foxx: could not switch off the automatic challenge solver" >&2; exit 1; }
# HTTP 406 (Fastly's bot check) on a Mozilla auth/API call made directly now fails over to the user's relay
# (network.api_relay) the way HTTP 451 / unreachable already did; nothing is solved automatically.
N="$W/core/internal/service/network.go"
if ! grep -q 'boltxRelayOn406' "$N"; then
  perl -0pi -e 's/(\tcase err == nil && resp\.StatusCode == http\.StatusUnavailableForLegalReasons && retryable:\n\t\tresp\.Body\.Close\(\)\n\t\treturn nil, "HTTP 451", fmt\.Errorf\("%s: HTTP 451", req\.URL\.Host\)\n)/$1\tcase err == nil && resp.StatusCode == http.StatusNotAcceptable && retryable && rt == t.direct && boltxRelayOn406:\n\t\t\/\/ BoltX: Fastly bot check (HTTP 406) on the direct way: try the user relay, never solve it here.\n\t\tresp.Body.Close()\n\t\treturn nil, "HTTP 406", fmt.Errorf("%s: HTTP 406 (bot check)", req.URL.Host)\n/' "$N"
  printf '\n// boltxRelayOn406: set by BoltX\x27s build (HTTP 406 on the direct way fails over to the relay).\nvar boltxRelayOn406 = true\n' >> "$N"
fi
grep -q 'rt == t.direct && boltxRelayOn406' "$N" || { echo "Foxx: could not add the 406 relay failover" >&2; exit 1; }
# BoltX build.14: fixed local ports. The core's WARP engine takes BoltX's Foxx WARP range (its first free port of
# DefaultPort..DefaultPort+2, set by the launcher's -warp-port) instead of 10830, which Geph used; the private
# dashboard takes BoltX's dashboard port when it is free.
WG="$W/core/internal/warp/warp.go"
if ! grep -q 'boltx: DefaultPort is a var' "$WG"; then
  perl -0pi -e 's/const DefaultPort = 10830\n/var DefaultPort = 10830 \/\/ boltx: DefaultPort is a var (set by BoltX\x27s launcher)\n/' "$WG"
  perl -0pi -e 's/for _, addr := range \[\]string\{fmt\.Sprintf\("127\.0\.0\.1:%d", DefaultPort\), "127\.0\.0\.1:0"\}/for _, addr := range []string{fmt.Sprintf("127.0.0.1:%d", DefaultPort), fmt.Sprintf("127.0.0.1:%d", DefaultPort+1), fmt.Sprintf("127.0.0.1:%d", DefaultPort+2), "127.0.0.1:0"}/' "$WG"
fi
grep -q 'boltx: DefaultPort is a var' "$WG" && grep -q 'DefaultPort+2' "$WG" || { echo "Foxx: could not patch the WARP engine port" >&2; exit 1; }
D="$W/core/internal/service/daemon.go"
grep -q 'boltxDashboardListen()' "$D" || perl -0pi -e 's/(\t\tif d\.privateDashboard \{\n\t\t\tlisten = )"127\.0\.0\.1:0"/$1boltxDashboardListen()/' "$D"
grep -q 'listen = boltxDashboardListen()' "$D" || { echo "Foxx: could not patch the dashboard port" >&2; exit 1; }
# BoltX build.14: the ports Mozilla's proxy does not connect to (853 DoT, 5222 XMPP, 8883 MQTT, ...) go through a
# WARP engine of their own while the core's WARP does not carry the connections (routing.warp_other_ports).
R="$W/core/internal/proxy/route.go"
grep -q 'dial := boltxOtherDial()' "$R" || perl -0pi -e 's/(port == DNSPort \|\| Carried\(host, port\) \|\| warpOtherPortsOff\.Load\(\) \{\n\t\treturn nil, false, nil\n\t\}\n)\tdial := warpDial\.Load\(\)\n/$1\tdial := boltxOtherDial()\n/' "$R"
grep -q 'dial := boltxOtherDial()' "$R" || { echo "Foxx: could not patch the other-port route" >&2; exit 1; }
U="$W/core/internal/proxy/udp.go"
if ! grep -q 'boltxSideUDPFor(port)' "$U"; then
  perl -0pi -e 's/(\n\t\/\/ Through WARP while it carries the connections: what the WARP rules)/\n\tif open := boltxSideUDPFor(port); open != nil {\n\t\tctx, cancel := context.WithTimeout(context.Background(), warpTunnelTimeout)\n\t\tdefer cancel()\n\t\ttunnel, err := (*open)(ctx, authority)\n\t\tif err != nil {\n\t\t\treturn nil, &WarpError{err}\n\t\t}\n\t\tlogx.Debug("route WARP (BoltX other ports) target=%s udp", logx.Target(authority))\n\t\treturn countedUDPTunnel{UDPTunnel: tunnel, up: &o.meter.up, down: &o.meter.down, route: RouteWarp}, nil\n\t}$1/' "$U"
fi
grep -q 'boltxSideUDPFor(port)' "$U" || { echo "Foxx: could not patch the other-port UDP route" >&2; exit 1; }
cp "$ROOT/native/foxx/boltx_side_proxy.go" "$W/core/internal/proxy/boltx_side.go"
cp "$ROOT/native/foxx/boltx_side_test.go" "$W/core/internal/proxy/boltx_side_test.go"
cp "$ROOT/native/foxx/boltx_side_service.go" "$W/core/internal/service/boltx_side.go"
cp "$ROOT/native/foxx/relay406_test.go" "$W/core/internal/service/boltx_relay406_test.go"
mkdir -p "$W/core/cmd/boltxfoxx" && cp "$ROOT/native/foxx/main.go" "$W/core/cmd/boltxfoxx/main.go"
export GOTOOLCHAIN=local GOFLAGS=-mod=mod CGO_ENABLED=1 GOOS=android GOARCH=arm64
export CC="$TC/aarch64-linux-android29-clang" CXX="$TC/aarch64-linux-android29-clang++"
mkdir -p "$ROOT/app/src/main/jniLibs/arm64-v8a"
( cd "$W/core" && go build -trimpath -ldflags="-s -w -checklinkname=0 -extldflags=-Wl,-z,max-page-size=16384,-z,common-page-size=16384" \
    -o "$ROOT/app/src/main/jniLibs/arm64-v8a/libfoxx.so" ./cmd/boltxfoxx )
# Host build of the same launcher for the CI smoke test (linux/amd64; the core/mobile Android files are skipped).
mkdir -p "$ROOT/.natives/foxx-host"
( cd "$W/core" && GOOS=linux GOARCH=amd64 CGO_ENABLED=1 CC=gcc CXX=g++ go build -trimpath -o "$ROOT/.natives/foxx-host/foxx" ./cmd/boltxfoxx )
# Prove the 406 -> relay failover on the host (real HTTP servers, no Mozilla account).
( cd "$W/core" && GOOS=linux GOARCH=amd64 CGO_ENABLED=1 CC=gcc CXX=g++ go test -count=1 -run 'TestBoltXRelayOn406' ./internal/service/ )
# Prove the routing of the ports Mozilla does not connect to (side WARP / core WARP / none) on the host.
( cd "$W/core" && GOOS=linux GOARCH=amd64 CGO_ENABLED=1 CC=gcc CXX=g++ go test -count=1 -run 'TestBoltXOtherPortRoute' ./internal/proxy/ )
