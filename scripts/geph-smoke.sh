#!/usr/bin/env bash
# Smoke test of the Geph5 core with BoltX's generated config (GephConfigTest.smokeDump): the same pinned
# geph5-client source, built for the CI host (.natives/geph5-host). Fails on a crash or a config the client
# rejects; reaching Geph's broker/exits from CI is reported but not required.
set -uo pipefail
cd "$(dirname "$0")/.."
ROOT="$PWD"; W="$ROOT/.natives/geph-smoke"; rm -rf "$W"; mkdir -p "$W"
BIN="$ROOT/.natives/geph5-host/geph5-client"
test -x "$BIN" || { echo "geph5-client host build missing"; exit 1; }
file app/src/main/jniLibs/arm64-v8a/libgeph5.so | grep -q 'ARM aarch64' || { echo "libgeph5.so is not an arm64 executable"; exit 1; }
GEPH_SMOKE_DIR="$W" gradle --no-daemon -q :app:testDebugUnitTest --tests 'app.boltx.GephConfigTest' || exit 1
test -s "$W/dry.json" || { echo "config not generated"; exit 1; }
rpc() { python3 - "$1" "$2" "${3:-[]}" <<'PY'
import json,socket,sys
s=socket.create_connection(("127.0.0.1",int(sys.argv[1])),5); s.settimeout(30)
s.sendall((json.dumps({"jsonrpc":"2.0","method":sys.argv[2],"params":json.loads(sys.argv[3]),"id":1})+"\n").encode())
print(s.makefile().readline().strip())
PY
}
crashed() { grep -qE 'panicked|SIGSEGV|stack overflow' "$1"; }
export RUST_LOG=geph5_client=info,warn
# 1) control-only client (what the app runs for sign-up / exit list): must start and answer RPC.
"$BIN" --config "$W/dry.json" > "$W/dry.log" 2>&1 & P=$!
ok=""; for i in $(seq 1 30); do r=$(rpc 18831 conn_info 2>/dev/null) && { ok=1; break; }; sleep 0.5; done
[ -n "$ok" ] || { echo "control port never opened"; cat "$W/dry.log"; exit 1; }
echo "conn_info: $r"
echo "$r" | grep -q '"result"' || { echo "bad RPC answer"; exit 1; }
# Free sign-up through Geph's own flow (network dependent: reported, not required).
SECRET=""
idx=$(rpc 18831 start_registration 2>/dev/null | python3 -c 'import json,sys;r=json.load(sys.stdin).get("result");print(r.get("Ok") if isinstance(r,dict) else r)' 2>/dev/null)
if [ -n "$idx" ] && [ "$idx" != None ]; then
  for i in $(seq 1 120); do
    p=$(rpc 18831 poll_registration "[$idx]" 2>/dev/null)
    SECRET=$(echo "$p" | python3 -c 'import json,sys;r=json.load(sys.stdin).get("result");r=r.get("Ok",r) if isinstance(r,dict) else {};print(r.get("secret") or "")' 2>/dev/null)
    [ -n "$SECRET" ] && break; sleep 1
  done
fi
[ -n "$SECRET" ] && echo "free sign-up: OK (secret not printed)" || echo "::warning::free sign-up did not finish from CI (network)"
if [ -n "$SECRET" ]; then
  ns=$(rpc 18831 net_status 2>/dev/null | python3 -c 'import json,sys;r=json.load(sys.stdin)["result"];r=r.get("Ok",r);e=r["exits"];print(len(e),"exits,",sum(1 for v in e.values() if "Free" in v[2].get("allowed_levels",[])),"free")' 2>/dev/null)
  echo "net_status: ${ns:-unavailable}"
fi
kill -0 $P 2>/dev/null || { echo "control client died"; cat "$W/dry.log"; exit 1; }
kill $P; wait $P 2>/dev/null
crashed "$W/dry.log" && { cat "$W/dry.log"; exit 1; }
# 2) tunnel client: must stay up for 45 s without crashing.
python3 -c "import sys;p=sys.argv[1];t=open(p).read().replace('__SECRET__',sys.argv[2]);open(p,'w').write(t)" "$W/run.json" "$SECRET"
"$BIN" --config "$W/run.json" > "$W/run.log" 2>&1 & P=$!
code=""
for i in $(seq 1 45); do
  sleep 1; kill -0 $P 2>/dev/null || { wait $P; code=$?; break; }
  if [ -n "$SECRET" ] && [ -z "${via:-}" ]; then
    c=$(curl -s -o /dev/null -w '%{http_code}' --max-time 5 --socks5-hostname 127.0.0.1:18830 https://www.gstatic.com/generate_204 || true)
    [ "$c" = 204 ] && { via=1; echo "traffic through Geph SOCKS: HTTPS 204"; }
  fi
done
[ -z "${via:-}" ] && echo "::warning::no traffic through Geph from CI within 45 s (network)"
kill $P 2>/dev/null; wait $P 2>/dev/null
tail -n 15 "$W/run.log" | sed -E 's/[A-Za-z0-9_-]{40,}/<redacted>/g'
if crashed "$W/run.log" || { [ -n "$code" ] && [ "$code" -ge 128 ]; }; then echo "geph5-client crashed (exit $code)"; exit 1; fi
if [ -n "$code" ]; then echo "geph5-client exited early with $code"; grep -qi 'unknown field\|invalid type\|missing field' "$W/run.log" && exit 1; fi
echo "Geph smoke test passed"
