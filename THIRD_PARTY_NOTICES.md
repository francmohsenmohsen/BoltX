# Third-party notices

BoltX is licensed under the GNU General Public License v3.0 (see `LICENSE`). It bundles the following third-party assets:

| Asset | Location | Source | License |
|---|---|---|---|
| Vazirmatn font (Regular, Medium, Bold) | `app/src/main/res/font/vazirmatn_*.ttf` | https://github.com/rastikerdar/vazirmatn — © 2015 The Vazirmatn Project Authors | SIL Open Font License 1.1 (`third_party/licenses/Vazirmatn-OFL.txt`) |
| Inter font (Regular, Medium, SemiBold, Bold) v4.1 | `app/src/main/res/font/inter_*.ttf` | https://github.com/rsms/inter — © 2016 The Inter Project Authors | SIL Open Font License 1.1 (`third_party/licenses/Inter-OFL.txt`) |
| Archivo font (static Regular, Medium, Bold and Expanded Medium/Bold instances of the variable font) | `app/src/main/res/font/archivo_*.ttf` | https://github.com/Omnibus-Type/Archivo via google/fonts — © 2020 The Archivo Project Authors | SIL Open Font License 1.1 (`third_party/licenses/Archivo-OFL.txt`) |
| Country flags (255 flags, rasterised to 480 px WebP) | `app/src/main/assets/flags/*.webp` | https://github.com/hampusborgos/country-flags (sources from Wikimedia Commons) | Public domain (national flags are not subject to copyright; usage restrictions of individual countries may apply) |

The font license texts are also shipped inside the APK under `assets/licenses/`.

Android Jetpack libraries (AndroidX, Jetpack Compose, Material Icons) are used under the Apache License 2.0.

## VPN engines bundled in the APK

These are not stored in this repository; `scripts/fetch-natives.sh` downloads the pinned versions (verified by SHA-256 or pinned to a commit) and builds them at build time.

| Component | Version / pin | Source | License |
|---|---|---|---|
| Xray-core (inside libv2ray.aar) | as built into AndroidLibXrayLite v26.12.27 | https://github.com/XTLS/Xray-core | MPL-2.0 |
| AndroidLibXrayLite, Patt build (`libv2ray.aar`, gomobile binding of Xray-core) | release `v26.12.27`, sha256 `b3de4fd0ba66d2d4a0cff38cb9cf3e2e4a4bafd372106be0cc04d4bf1b7826b8` | https://github.com/patterniha/AndroidLibXrayLite | LGPL-3.0 (corresponding source: the tagged repo + `libv2ray-sources.jar` on the same release) |
| geoip.dat / geosite.dat (Iran routing data, shipped inside the AAR) | as bundled in AndroidLibXrayLite v26.12.27 | https://github.com/FDeghy/Iran-v2ray-rules | GPL-3.0 |
| geoip-only-cn-private.dat (inside the AAR, excluded from the APK) | — | https://github.com/Loyalsoldier/geoip | CC-BY-SA-4.0 |
| usque (Cloudflare WARP MASQUE / connect-ip client; built from source with Go + NDK as the executable `libusque.so`) | commit `671805cc9fd54748ace416710c886d556fb33bd0` + BoltX patch in `native/usque/` (TLS record fragmentation for HTTP/2, STUN packets before QUIC) | https://github.com/Diniboy1123/usque (uses quic-go MIT, connect-ip-go fork MIT, gVisor Apache-2.0, wireguard-go MIT, cobra Apache-2.0, txthinking/socks5 MIT) | MIT — compatible with GPL-3.0; the patched files are distributed under MIT as well |
| Lantern core (radiance + its sing-box fork, built headless with the `novpn` tag as the executable `libboltxlantern.so` from BoltX's launcher `native/lantern/main.go` and build script `native/lantern/build.sh`) | getlantern/radiance commit `3b8106bd4142326a3202a7a4ff510d7435eab9fd` — the same pin, launcher design and Android build patches (no interface auto-detect, sing-tun netlink probe, outline-sdk lookupCNAME for static builds) as the user's own Zhian app, which is based on Aether Mobile (CluvexStudio/Aether, GPL-3.0) | https://github.com/getlantern/radiance (and its Go dependencies: sing-box fork GPL-3.0-or-later, outline-sdk Apache-2.0, …); https://github.com/CluvexStudio/Aether | GPL-3.0 — corresponding source: radiance at that commit + `native/lantern/` in this repo |
| Geph5 client (geph5-client, official Geph client daemon, built unmodified from source with Rust + NDK as the executable `libgeph5.so`; build script `native/geph5/build.sh`) | geph-official/geph5 commit `36d4053f051e3a3d9f462e387f8d879ced88cb2a` | https://github.com/geph-official/geph5 (vendored OpenSSL Apache-2.0, Rust crates MIT/Apache-2.0) | geph5-client MPL-2.0, geph5 libraries ISC — both compatible with GPL-3.0; corresponding source: geph5 at that commit |
| Foxx core = Arman VPN core (unofficial Go client for Mozilla's Firefox VPN / IP Protection: Firefox Accounts sign-in, Guardian ProxyPass, MASQUE/HTTP CONNECT through Mozilla's Fastly proxies, uTLS, TLS fragmentation, relay, upstream proxy, web panel), built with BoltX's headless launcher `native/foxx/main.go` (uses the core's own `core/mobile` Android entry points) as the executable `libfoxx.so`; build script `native/foxx/build.sh` | armanlife/arman-vpn-client commit `dd90ff99e4e2aa3006154ef12a37e58cc0629689` (`core/`) | https://github.com/armanlife/arman-vpn-client (and its Go dependencies: quic-go MIT, refraction-networking/utls BSD-3-Clause, sagernet sing/sing-tun/gvisor GPL-3.0-or-later/Apache-2.0, golang.org/x BSD-3-Clause; panel flags flag-icons MIT) | GPL-3.0 — corresponding source: arman-vpn-client at that commit + `native/foxx/` in this repo |
| Aether engine = Aether built without Tor / Psiphon / pluggable transports (Cloudflare WARP over MASQUE / gool / MASQUE-in-MASQUE / WireGuard) as `libaether.so`: BoltX's own core «اتر» runs it directly (BoltX passes only command-line flags; `app/src/main/java/app/boltx/vpn/Aether.kt`), and the Foxx core runs it as its WARP engine (to reach Mozilla through WARP, and for the ports Mozilla's proxy refuses). The Linux build of the same release is used only by the CI smoke tests | arman-org/Aether release `arman-v2.5.0-1`, `aether-android-arm64-v8a.tar.gz` SHA-256 `376b27f4eff616f312827bd848e314033355d37e51b0d71e20a0d7296ff3067d` (fetched by `scripts/fetch-natives.sh`; CI host builds `aether-linux-x86_64.tar.gz` / `aether-linux-arm64.tar.gz` pinned to the release's SHA256SUMS.txt) | https://github.com/arman-org/Aether (fork of https://github.com/CluvexStudio/Aether) | AGPL-3.0 — corresponding source: arman-org/Aether at tag `arman-v2.5.0-1` |
| zxing-android-embedded + ZXing core (QR scanning) | 4.3.0 / 3.5.3 (Maven Central) | https://github.com/journeyapps/zxing-android-embedded, https://github.com/zxing/zxing | Apache-2.0 |
| hev-socks5-tunnel (tun2socks, built from source with the NDK as `libhev-socks5-tunnel.so`) | release `2.21.0`, tarball sha256 `c44024187f71ddcda046e719aae4176db53838601c0b76e92457046ef56c59fc` | https://github.com/heiher/hev-socks5-tunnel (bundles lwIP — BSD-3-Clause, libyaml — MIT, hev-task-system — MIT) | MIT |

### WARP
BoltX registers a **free** Cloudflare WARP device on the user's phone through Cloudflare's public client API (`api.cloudflareclient.com`), the same way the official 1.1.1.1 app creates a free account (MASQUE: `usque register`, which also enrolls the device's own P-256 key; WireGuard: its own X25519 key). A WARP+ license key is only used if the user pastes their own. It connects over MASQUE (HTTP/2 or HTTP/3, via usque) or userspace WireGuard (Xray's WireGuard outbound). No shared, purchased or third-party accounts or keys are bundled. "Cloudflare" and "WARP" are trademarks of Cloudflare, Inc.

The default SNI list for MASQUE over HTTP/2 (chatgpt.com, www.chess.com, auth.vercel.com, hcaptcha.com) and the endpoint pools/ports are facts reported publicly (e.g. iprodev/NovraCore docs, Xray-docs WARP page, vernette/warpscout); no code was taken from those projects.

### Lantern
On first use BoltX's Lantern core creates a **free Lantern user** with Lantern's own backend exactly as the Lantern app does (radiance `NewUser`), and then fetches Lantern's server config through radiance's own domain-fronting. No credentials are bundled or borrowed. Telemetry to Lantern is off unless the user turns it on. "Lantern" is a trademark of Brave New Software Project, Inc.

### Geph
On first use BoltX creates a **free** Geph account with geph5-client's own sign-up (`start_registration`: the Geph broker hands out a proof-of-work puzzle that the client solves on the phone, then issues an account secret). No shared or purchased accounts are bundled; the free exits Geph offers are the only ones listed. Broker addresses and public keys are the defaults of the official Geph app.

### Foxx
Foxx signs in only with the user's **own** Firefox Account, on Mozilla's own sign-in page (accounts.firefox.com) shown inside BoltX; any email code, authenticator code or CAPTCHA is answered by the user there. BoltX's Foxx screens are its own and use the core's local API; the core's web panel is not shown. BoltX never solves Mozilla's bot check automatically; on HTTP 406 / 451 the core retries through the user's own relay. It uses Mozilla's Firefox VPN (IP Protection) service within each account's own quota; no accounts are bundled and no entitlement or quota is bypassed. "Mozilla" and "Firefox" are trademarks of the Mozilla Foundation; Foxx is not affiliated with Mozilla.

### Pinned for later cores (not bundled yet)
| Core | Pin | Why | License |
|---|---|---|---|
| Shir-o-Khorshid | shirokhorshid/shirokhorshid-android release "ShirOKhorshid 2026.12.28", tag `v2026.12.28-9a55795`, commit `9a5579594008912bda7dd36226cdd9700cf0baa1`; tunnel-core `shirokhorshid/psiphon-tunnel-core@2026.12.28` | requested latest release | GPL-3.0 |

## VPN core logos (Protocols tab, Home core pill)

The logos below are trademarks of their respective owners. BoltX shows them **only to identify** which third-party protocol / network / service a connection mode uses (nominative use). BoltX is not affiliated with, sponsored or endorsed by any of these projects or companies. The logo files are **not** covered by BoltX's GPL-3.0 license; where a logo came from an open-source repository, that repository's license covers the file's copyright, but trademark rights are reserved by the owner. Each logo was taken unchanged in colour from the project's own official source and only resized / round-masked (and, for adaptive-icon foregrounds, cropped to the round-launcher safe zone at draw time).

| Core | File | Official source | Owner / note |
|---|---|---|---|
| Auto (هوشمند) | `drawable/ic_boltx_logo.xml` | BoltX's own logo | BoltX (GPL-3.0) |
| Xray | `drawable/logo_xray.xml` (vector) | https://github.com/XTLS/Xray-docs-next/blob/main/docs/public/logo-light.svg | Project X / XTLS (repo license CC-BY-SA-4.0); mark of Project X |
| Psiphon | `drawable-nodpi/logo_psiphon.webp` | https://github.com/Psiphon-Inc/psiphon-android/blob/master/app/src/main/ic_launcher-playstore.png | Psiphon Inc. (code GPL-3.0); "Psiphon" is a trademark of Psiphon Inc. |
| Shir-o-Khorshid | `drawable-nodpi/logo_khorshid.webp` | https://github.com/shirokhorshid/shirokhorshid-android/blob/master/app/src/ic_launcher-playstore.png | Shir-o-Khorshid project (GPL-3.0) |
| WARP | `drawable/logo_warp.xml` (vector) | https://github.com/cloudflare/cloudflare-docs/blob/production/src/icons/1.1.1.1.svg (the 1.1.1.1 / WARP app mark, drawn white on Cloudflare orange) | Cloudflare, Inc. (docs repo CC-BY-4.0) — "Cloudflare", "1.1.1.1", "WARP" are trademarks of Cloudflare |
| Lantern | `drawable/logo_lantern.xml` (vector) | https://github.com/getlantern/lantern/blob/main/assets/images/app_icon.svg | Brave New Software Project, Inc. (GPL-3.0); "Lantern" trademark |
| Aether | `drawable/logo_aether.xml` (vector) | https://github.com/QW-AI-Code/Aether/blob/main/app/src/main/res/drawable/ic_launcher_foreground.xml (+ its launcher background colour) | Aether Mobile authors (repo license file not machine-detected; upstream Aether engine is AGPL-3.0) |
| MASQUE | `drawable/logo_masque.xml` (vector) | https://github.com/cloudflare/cloudflare-docs/blob/production/src/icons/warp-client.svg — **no official MASQUE logo exists** (IETF protocol); Cloudflare WARP client mark used because BoltX's MASQUE mode runs over Cloudflare's WARP network | Cloudflare, Inc. trademark |
| Tor | `drawable/logo_tor.xml` (vector) | https://media.torproject.org/image/Onion%20Icon/Onion_Color.svg | The Tor Project, Inc. — the onion logo is a registered trademark; used per the Tor trademark FAQ (identifying use, unmodified) |
| AmneziaWG | `drawable-nodpi/logo_amneziawg.webp` | https://github.com/amnezia-vpn/amnezia-client/blob/dev/client/android/res/mipmap-xxxhdpi/ic_launcher_foreground.png on its `ic_launcher_background.xml` gradient | Amnezia VPN (GPL-3.0) |
| WireGuard | `drawable/logo_wireguard.xml` (vector) | https://github.com/WireGuard/wireguard-android/blob/master/ui/src/main/res/drawable/ic_launcher_foreground.xml (background #871719 from the same app) | "WireGuard" and the WireGuard logo are registered trademarks of Jason A. Donenfeld (file Apache-2.0) |
| Proton VPN | `drawable/logo_proton.xml` (vector) | https://github.com/ProtonVPN/android-app/blob/master/app/src/main/res/drawable-v24/ic_launcher_foreground.xml | Proton AG (GPL-3.0); "Proton" trademark of Proton AG |
| Windscribe | `drawable-nodpi/logo_windscribe.webp` | https://github.com/Windscribe/Android-App/blob/main/base/src/main/ws_launcher-playstore.png | Windscribe Limited (repo license GPL-2.0); trademark of Windscribe |
| Foxx (Mozilla's Firefox VPN network) | `drawable/logo_fox.xml` (vector) | Original fox mark drawn for BoltX (no third-party artwork) | BoltX (GPL-3.0) |
| Geph | `drawable-nodpi/logo_geph.webp` | https://github.com/geph-official/gephgui-wry/blob/master/src/logo-naked.png | Geph project (repo has no license file); used only as an identifying mark |
| OpenRung | `drawable-nodpi/logo_openrung.webp` | https://github.com/openrung/openrung-mobile-app (android/app/src/main/res/mipmap-xxhdpi/ic_launcher_foreground.png + ic_launcher_bg.png) | OpenRung Foundation (repo license GPL-3.0) |
| URnetwork | `drawable/logo_urnetwork.xml` (vector) | https://github.com/urnetwork/android/blob/main/app/app/src/main/res/drawable/ic_launcher_foreground.xml (background #101010 from the same app) | URnetwork (repo license MPL-2.0) |
| BelNet | `drawable-nodpi/logo_belnet.webp` | https://github.com/Beldex-Coin/belnet-app/blob/master/android/app/src/main/ic_launcher-playstore.png | Beldex (repo license GPL-3.0); "BelNet"/"Beldex" are marks of Beldex |
| Telegram proxy | `drawable/logo_telegram.xml` (vector) + gradient #2AABEE→#229ED9 | https://telegram.org/img/t_logo.svg | Telegram FZ-LLC — "Telegram" and its logo are trademarks of Telegram |
| Opera proxy | `drawable-nodpi/logo_opera.webp` | https://www.opera.com/ (official apple-touch-icon 180×180) | Opera Norway AS — "Opera" and the O logo are trademarks of Opera |
| VPN Gate | — (monogram "VG") | No logo file reachable from the official site (vpngate.net blocks automated download); clean monogram used | University of Tsukuba VPN Gate project |
| sing-box | `drawable/logo_singbox.xml` (vector) | https://github.com/SagerNet/sing-box-for-android/blob/dev/app/src/main/res/drawable/ic_launcher_foreground.xml (background #ECEFF1 from the same app) | SagerNet (repo license not machine-detected; sing-box is GPL-3.0-or-later) |
| DNSTT | — (monogram "DNS") | The project (https://www.bamsoftware.com/software/dnstt/) publishes no logo | David Fifield (public domain software) |
