#!/usr/bin/env bash
# Smoke test of the «اتر» core: the exact command lines BoltX builds (AetherTest.smokeDump) run on the Linux
# build of the same Aether release the APK ships (arman-org/Aether arman-v2.4.0-1). Each must start and keep
# running without a usage error or a crash and ask nothing; reaching Cloudflare from CI is reported, not required.
set -uo pipefail
cd "$(dirname "$0")/.."
ROOT="$PWD"; W="$ROOT/.natives/aether-smoke"; rm -rf "$W"; mkdir -p "$W"
BIN="$ROOT/.natives/aether-host/aether"
test -x "$BIN" || { echo "aether host binary missing"; exit 1; }
if [ -f app/src/main/jniLibs/arm64-v8a/libaether.so ]; then
  file app/src/main/jniLibs/arm64-v8a/libaether.so | grep -q 'ARM aarch64' || { echo "libaether.so is not arm64"; exit 1; }
fi
[ -s "$W/cmds.txt" ] || AETHER_SMOKE_DIR="$W" gradle --no-daemon -q :app:testDebugUnitTest --tests 'app.boltx.AetherTest' || exit 1
[ -s "$W/cmds.txt" ] || { echo "AetherTest wrote no command lines"; exit 1; }
n=0; fail=0; traffic=0
while IFS= read -r line; do
  n=$((n+1)); mkdir -p "$W/$((n-1))"
  mapfile -t args < <(python3 -c 'import json,sys;[print(a) for a in json.loads(sys.argv[1])[1:]]' "$line")
  args=("${args[@]//__DIR__/$W}")
  port=$(printf '%s\n' "${args[@]}" | grep -m1 '^127.0.0.1:' | cut -d: -f2)
  "$BIN" "${args[@]}" < /dev/null > "$W/run$n.log" 2>&1 & P=$!
  up=""
  for i in $(seq 1 30); do
    sleep 1; kill -0 $P 2>/dev/null || break
    if [ -z "$up" ] && grep -q 'socks5 server listening' "$W/run$n.log" && \
       curl -s -o /dev/null --max-time 5 --socks5-hostname "127.0.0.1:$port" https://www.gstatic.com/generate_204; then up=1; traffic=$((traffic+1)); break; fi
  done
  alive=yes; ec=0
  if kill -0 $P 2>/dev/null; then kill $P; wait $P 2>/dev/null; else alive=no; wait $P; ec=$?; fi
  echo "cmd $n (${args[*]:5}): alive=$alive exit=$ec traffic=${up:-no}"
  if [ "$alive" = no ] && [ "$ec" != 0 ]; then fail=1; tail -n 15 "$W/run$n.log"; fi
  if grep -qiE 'panicked|unexpected argument|unknown (flag|option|argument)|invalid value|SIGSEGV' "$W/run$n.log"; then fail=1; tail -n 15 "$W/run$n.log"; fi
done < "$W/cmds.txt"
[ $n -ge 4 ] || { echo "expected 4 command lines, got $n"; exit 1; }
echo "$traffic of $n command lines carried traffic from this host (reported, not required)"
[ $fail = 0 ] && echo "Aether smoke test passed" || { echo "Aether smoke test FAILED"; exit 1; }
