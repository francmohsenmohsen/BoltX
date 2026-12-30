#!/usr/bin/env bash
# End-to-end check of BoltX's generated Xray configs in the same core the APK ships (patterniha's
# AndroidLibXrayLite + Xray-core, built for the CI host): a local VLESS-REALITY-Vision and VMess server,
# then each generated config is started through libv2ray's StartLoop / MeasureOutboundDelay and real
# HTTPS (and a UDP DNS query) is sent through its SOCKS port. Fails the build if any of it does not work.
set -euo pipefail
cd "$(dirname "$0")/.."
ROOT="$PWD"; W="$ROOT/.natives/e2e"; rm -rf "$W"; mkdir -p "$W/assets"
XRAY_TAG=v26.12.27
curl -fsSL "https://codeload.github.com/patterniha/AndroidLibXrayLite/tar.gz/refs/tags/$XRAY_TAG" | tar xz -C "$W"
LIB="$W/AndroidLibXrayLite-${XRAY_TAG#v}"
mkdir -p "$LIB/cmd/harness" && cp "$ROOT/scripts/xray-e2e/harness.go" "$LIB/cmd/harness/main.go"
export GOTOOLCHAIN=local GOFLAGS=-mod=mod CGO_ENABLED=0
unset GOOS GOARCH GOARM CC CXX
( cd "$LIB" && go build -o "$W/harness" ./cmd/harness && go build -o "$W/xray" github.com/xtls/xray-core/main )
unzip -q -o -j app/libs/libv2ray.aar 'assets/geoip.dat' 'assets/geosite.dat' -d "$W/assets"

keys=$("$W/xray" x25519); PRIV=$(echo "$keys" | awk -F': ' '/PrivateKey/{print $2}'); PUB=$(echo "$keys" | awk -F': ' '/Password|PublicKey/{print $2}' | head -1)
UUID=$("$W/xray" uuid)
# WireGuard server (Xray's own wireguard inbound) for the generated WARP configs: obfuscation junk must not break the handshake.
wgs=$("$W/xray" wg); WGS_PRIV=$(echo "$wgs" | awk -F': ' '/PrivateKey/{print $2}'); WGS_PUB=$(echo "$wgs" | awk -F': ' '/Password|PublicKey/{print $2}' | head -1)
wgc=$("$W/xray" wg); WGC_PRIV=$(echo "$wgc" | awk -F': ' '/PrivateKey/{print $2}'); WGC_PUB=$(echo "$wgc" | awk -F': ' '/Password|PublicKey/{print $2}' | head -1)
echo "$WGC_PRIV $WGS_PUB" > "$W/wg.txt"
# Self-signed TLS for the VLESS-XHTTP-TLS server the JSON-subscription fixture points at (pinned by SHA-256, as real subs do).
openssl req -x509 -newkey ec -pkeyopt ec_paramgen_curve:prime256v1 -nodes -keyout "$W/key.pem" -out "$W/cert.pem" -days 3 \
  -subj /CN=boltx.test -addext subjectAltName=DNS:boltx.test 2>/dev/null
PIN=$(openssl x509 -in "$W/cert.pem" -outform der | sha256sum | cut -d' ' -f1)
cat > "$W/server.json" <<JSON
{"log":{"loglevel":"warning"},"inbounds":[
{"port":24433,"listen":"127.0.0.1","protocol":"vless","settings":{"clients":[{"id":"$UUID","flow":"xtls-rprx-vision"}],"decryption":"none"},
 "streamSettings":{"network":"tcp","security":"reality","realitySettings":{"dest":"www.speedtest.net:443","serverNames":["www.speedtest.net"],"privateKey":"$PRIV","shortIds":["ab12"]}}},
{"port":20086,"listen":"127.0.0.1","protocol":"vmess","settings":{"clients":[{"id":"$UUID"}]},"streamSettings":{"network":"tcp"}},
{"port":24443,"listen":"127.0.0.1","protocol":"vless","settings":{"clients":[{"id":"$UUID"}],"decryption":"none"},
 "streamSettings":{"network":"xhttp","xhttpSettings":{"path":"/TR","mode":"auto"},"security":"tls",
  "tlsSettings":{"alpn":["h2","http/1.1"],"certificates":[{"certificateFile":"$W/cert.pem","keyFile":"$W/key.pem"}]}}}],
"outbounds":[{"protocol":"freedom"}]}
JSON
python3 - "$W/server.json" "$WGS_PRIV" "$WGC_PUB" <<'PY'
import json,sys
p=sys.argv[1]; c=json.load(open(p))
c["inbounds"].append({"port":25182,"listen":"127.0.0.1","protocol":"wireguard","settings":{"secretKey":sys.argv[2],"mtu":1420,
  "peers":[{"publicKey":sys.argv[3],"allowedIPs":["172.16.0.2/32"]}]}})
json.dump(c,open(p,"w"))
PY
echo '{"inbounds":[{"port":10870,"listen":"127.0.0.1","protocol":"socks","settings":{"udp":true}}],"outbounds":[{"protocol":"freedom"}]}' > "$W/up.json"
"$W/xray" run -c "$W/server.json" > "$W/server.log" 2>&1 & SRV=$!
"$W/xray" run -c "$W/up.json" > "$W/up.log" 2>&1 & UP=$!
trap 'kill $SRV $UP 2>/dev/null || true' EXIT
echo "vless://$UUID@127.0.0.1:24433?encryption=none&flow=xtls-rprx-vision&security=reality&sni=www.speedtest.net&fp=chrome&pbk=$PUB&sid=ab12&type=tcp&headerType=none#fi" > "$W/vless.txt"
python3 -c "import json,base64,sys;print('vmess://'+base64.b64encode(json.dumps({'v':'2','ps':'vm','add':'127.0.0.1','port':'20086','id':sys.argv[1],'aid':'0','scy':'auto','net':'tcp','type':'none','tls':''}).encode()).decode())" "$UUID" > "$W/vmess.txt"
# JSON subscription fixture (masked structure of a real one): legacy vnext, xhttp+tls, balancers, loopback, burstObservatory.
sed -e "s/__UUID__/$UUID/g" -e "s/__PIN__/$PIN/g" scripts/xray-e2e/json-sub.json > "$W/json-sub.txt"
sleep 2

BOLTX_E2E_DIR="$W" gradle --no-daemon -q :app:testDebugUnitTest --tests 'app.boltx.XrayE2eDump'
fail=0
for p in vless vmess wg; do
  out=$("$W/harness" delay "$W/assets" "$W/$p-ping.json" https://www.gstatic.com/generate_204 2>&1 | tail -1)
  echo "delay test $p: $out"; [[ "$out" =~ ^delay\ [1-9][0-9]*\ \<nil\> ]] || fail=1
done
# JSON profiles: the delay test runs the whole config (balancers, loopback fallback) and fetches generate_204 through it.
for f in json-auto-test json-single-test json-chain-test vless-full vmess-full vmess-allopts socks-upstream vless-via-socks wg-engine wg-light wg-balanced wg-heavy wg-off json-auto json-single json-chain; do
  "$W/harness" run "$W/assets" "$W/$f.json" > "$W/run-$f.log" 2>&1 & pid=$!
  sleep 2
  for try in 1 2 3; do  # json-auto: the balancer settles once its observatory has probed
    code=$(curl -s -o /dev/null -w '%{http_code}' --max-time 20 --socks5-hostname 127.0.0.1:10808 https://www.gstatic.com/generate_204 || true)
    [ "$code" = 204 ] && break; sleep 3
  done
  dns=$(timeout 15 python3 scripts/xray-e2e/udpdns.py www.google.com 2>&1 || true)
  echo "$f: HTTPS $code; UDP DNS via tunnel: $dns"
  kill $pid; wait $pid 2>/dev/null || true
  [ "$code" = 204 ] || { fail=1; cat "$W/run-$f.log"; }
  case "$f" in *-test|wg-*) ;; *full|*allopts|json-*) [[ "$dns" == answers* ]] || fail=1 ;; esac
done
[ $fail = 0 ] && echo "Xray end-to-end: all generated configs start in the Patt core and carry traffic" || { echo "Xray end-to-end FAILED"; exit 1; }
