# Third-party notices

BoltX is licensed under the GNU General Public License v3.0 (see `LICENSE`). It bundles the following third-party assets:

| Asset | Location | Source | License |
|---|---|---|---|
| Vazirmatn font (Regular, Medium, Bold) | `app/src/main/res/font/vazirmatn_*.ttf` | https://github.com/rastikerdar/vazirmatn — © 2015 The Vazirmatn Project Authors | SIL Open Font License 1.1 (`third_party/licenses/Vazirmatn-OFL.txt`) |
| Inter font (Regular, Medium, SemiBold, Bold) v4.1 | `app/src/main/res/font/inter_*.ttf` | https://github.com/rsms/inter — © 2016 The Inter Project Authors | SIL Open Font License 1.1 (`third_party/licenses/Inter-OFL.txt`) |
| Country flags (255 flags, rasterised to 480 px WebP) | `app/src/main/assets/flags/*.webp` | https://github.com/hampusborgos/country-flags (sources from Wikimedia Commons) | Public domain (national flags are not subject to copyright; usage restrictions of individual countries may apply) |

The font license texts are also shipped inside the APK under `assets/licenses/`.

Android Jetpack libraries (AndroidX, Jetpack Compose, Material Icons) are used under the Apache License 2.0.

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
| Mozilla VPN | `drawable/logo_mozilla.xml` (vector) | https://github.com/mozilla-mobile/mozilla-vpn-client/blob/main/android/resources/all/drawable/ic_launcher_foreground.xml (black background as in its iOS app icon) | Mozilla (repo MPL-2.0 per its LICENSE, not machine-detected); "Mozilla" is a trademark of the Mozilla Foundation |
| Geph | `drawable-nodpi/logo_geph.webp` | https://github.com/geph-official/gephgui-wry/blob/master/src/logo-naked.png | Geph project (repo has no license file); used only as an identifying mark |
| OpenRung | `drawable-nodpi/logo_openrung.webp` | https://github.com/openrung/openrung-mobile-app (android/app/src/main/res/mipmap-xxhdpi/ic_launcher_foreground.png + ic_launcher_bg.png) | OpenRung Foundation (repo license GPL-3.0) |
| URnetwork | `drawable/logo_urnetwork.xml` (vector) | https://github.com/urnetwork/android/blob/main/app/app/src/main/res/drawable/ic_launcher_foreground.xml (background #101010 from the same app) | URnetwork (repo license MPL-2.0) |
| BelNet | `drawable-nodpi/logo_belnet.webp` | https://github.com/Beldex-Coin/belnet-app/blob/master/android/app/src/main/ic_launcher-playstore.png | Beldex (repo license GPL-3.0); "BelNet"/"Beldex" are marks of Beldex |
| Telegram proxy | `drawable/logo_telegram.xml` (vector) + gradient #2AABEE→#229ED9 | https://telegram.org/img/t_logo.svg | Telegram FZ-LLC — "Telegram" and its logo are trademarks of Telegram |
| Opera proxy | `drawable-nodpi/logo_opera.webp` | https://www.opera.com/ (official apple-touch-icon 180×180) | Opera Norway AS — "Opera" and the O logo are trademarks of Opera |
| VPN Gate | — (monogram "VG") | No logo file reachable from the official site (vpngate.net blocks automated download); clean monogram used | University of Tsukuba VPN Gate project |
| sing-box | `drawable/logo_singbox.xml` (vector) | https://github.com/SagerNet/sing-box-for-android/blob/dev/app/src/main/res/drawable/ic_launcher_foreground.xml (background #ECEFF1 from the same app) | SagerNet (repo license not machine-detected; sing-box is GPL-3.0-or-later) |
| DNSTT | — (monogram "DNS") | The project (https://www.bamsoftware.com/software/dnstt/) publishes no logo | David Fifield (public domain software) |
| NaiveProxy | `drawable/logo_naive.xml` (vector) | https://github.com/klzgrad/naiveproxy/blob/master/apk/app/src/main/res/drawable/ic_launcher_foreground.xml (background #E91E63 from the same app) | klzgrad (BSD-3-Clause) |
