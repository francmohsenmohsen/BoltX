#!/usr/bin/env bash
# Smoke test of the Foxx core: BoltX's launcher (native/foxx/main.go) around the pinned Arman VPN core, built
# for the CI host. It must start, apply BoltX's listen/upstream settings, serve its panel behind the local
# token, hand out a one-time panel link (what the app's Foxx panel opens) and stop cleanly. No account is
# used; signing in to Mozilla is left to the phone.
set -uo pipefail
cd "$(dirname "$0")/.."
ROOT="$PWD"; W="$ROOT/.natives/foxx-smoke"; rm -rf "$W"; mkdir -p "$W/data"
BIN="$ROOT/.natives/foxx-host/foxx"
test -x "$BIN" || { echo "foxx host build missing"; exit 1; }
file app/src/main/jniLibs/arm64-v8a/libfoxx.so | grep -q 'ARM aarch64' || { echo "libfoxx.so is not an arm64 executable"; exit 1; }
fail() { echo "FAIL: $1"; sed -E 's/[A-Fa-f0-9]{32,}/<redacted>/g' "$W/out.log" | tail -n 30; exit 1; }
mkfifo "$W/in"; sleep 600 > "$W/in" & HOLD=$!
"$BIN" -data "$W/data" -off -socks 127.0.0.1:18850 -upstream 127.0.0.1:18899 < "$W/in" > "$W/out.log" 2>&1 & P=$!
trap 'kill $P $HOLD 2>/dev/null || true' EXIT
dash=""
for i in $(seq 1 60); do
  kill -0 $P 2>/dev/null || fail "launcher exited"
  dash=$(grep -o '"dashboard":"[^"]*"' "$W/out.log" | tail -1 | cut -d'"' -f4)
  [ -n "$dash" ] && break; sleep 0.5
done
[ -n "$dash" ] || fail "panel never came up"
echo "panel on $dash"
python3 - "$W/data/config.json" <<'PY' || fail "config not applied"
import json,sys
c=json.load(open(sys.argv[1]))
assert c["proxy"]["listen"]=="127.0.0.1:18850", c["proxy"]["listen"]
assert c["network"]["upstream_proxy"]=="127.0.0.1:18899", c["network"].get("upstream_proxy")
print("config: listen and upstream applied")
PY
for i in $(seq 1 20); do [ -s "$W/data/local-api.token" ] && break; sleep 0.5; done
TOKEN=$(cat "$W/data/local-api.token" 2>/dev/null)
[ -n "$TOKEN" ] || fail "no local token"
code=$(curl -s -o /dev/null -w '%{http_code}' -X POST "http://$dash/api/session/link" -H 'Content-Type: application/json' -d '{}')
case "$code" in 2*) fail "panel link answered $code without the token" ;; esac
link=$(curl -s -X POST "http://$dash/api/session/link" -H "X-Local-Token: $TOKEN" -H 'Content-Type: application/json' -d '{}')
path=$(echo "$link" | python3 -c 'import json,sys;print(json.load(sys.stdin)["path"])') || fail "no panel link: $link"
code=$(curl -s -o /dev/null -w '%{http_code}' -c "$W/jar" -L "http://$dash$path")
[ "$code" = 200 ] || fail "panel link opened with $code"
code=$(curl -s -o /dev/null -w '%{http_code}' -b "$W/jar" "http://$dash/app/")
[ "$code" = 200 ] || fail "panel page answered $code"
echo "panel: link without token refused, link with token signs in, /app/ 200"
kill $HOLD; wait $P; ec=$?
grep -qE 'panic:|SIGSEGV|fatal error' "$W/out.log" && fail "crash"
echo "stopped on stdin EOF (exit $ec)"
# The upstream BoltX set is removed again on the next start without one.
"$BIN" -data "$W/data" -off -socks 127.0.0.1:18850 -clear-upstream-if 127.0.0.1:18899 < /dev/null > "$W/out2.log" 2>&1
python3 -c "import json,sys;c=json.load(open(sys.argv[1]));assert c['network']['upstream_proxy']=='',c['network']['upstream_proxy'];print('config: BoltX upstream cleared')" "$W/data/config.json" || fail "upstream not cleared"
echo "Foxx smoke test passed"
