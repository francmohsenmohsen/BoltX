# BoltX

A modern Android VPN client, written from scratch in Kotlin + Jetpack Compose. Persian (RTL) first, English second.

## Cores in this build
- **Xray** (Patt build of AndroidLibXrayLite): vless / vmess / trojan / ss links, subscriptions (groups, update, dedupe), QR import, real delay test and TCPing, full advanced settings (fragment, mux, fingerprint, ALPN, SNI override, DNS, routing, inbounds, IPv6, sniffing, log level). Xray is also the router in front of every other core.
- **WARP**: MASQUE over HTTP/2 (default) or HTTP/3 through usque, or WireGuard + noise. Free account auto-registered on the phone, optional WARP+ key, endpoint scan with an SNI list, manual endpoint, learned routes per network.
- **Lantern** (v11.0.1 core, headless): free tier signed up with Lantern's backend the way the Lantern app does; server location, smart routing, ad blocking.
- **Auto**: tries cores in order; with smart auto the core that worked on the current network goes first.
- Other cores are shown as «به‌زودی» (coming soon) and have no settings until they really work.

Every setting shown is read by the engine; nothing is cosmetic.

## Build
CI builds signed release APKs (`arm64-v8a`, `armeabi-v7a`, `universal`) and publishes them to GitHub Releases; `preview/**` branches only build. Native cores are fetched / built by `scripts/fetch-natives.sh` (needs the Android NDK and Go 1.27.5). Locally: `gradle :app:assembleRelease` (Gradle 8.11, JDK 17).

Release signing reads repo secrets `BOLTX_KEYSTORE_B64` (base64 PKCS#12, alias `boltx`) and `BOLTX_KEYSTORE_PASSWORD`.

## License
GPL-3.0. See `THIRD_PARTY_NOTICES.md` for bundled engines, fonts, flags and logos.
