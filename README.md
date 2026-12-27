# BoltX

A modern Android VPN client, written from scratch in Kotlin + Jetpack Compose. Persian (RTL) first, English second.

**Status: 0.1.0 — UI shell.** The four tabs (Home, Protocols, Xray, Settings) are built; no VPN cores are connected yet. Connection, pings and exit IP on Home are mock data so the look and motion can be checked on a phone.

## Design
- Midnight `#070B14` + Persian turquoise `#1ED6C8`, glass cards, spring animations.
- Home: living fluid orb (AGSL shader on Android 13+, Canvas fallback below), waving flag of the exit country behind it.
- Protocols: 3D carousel of cores + slim list with signal and ping.
- Xray: subscription chips, compact server rows; import vless / vmess / trojan / ss links or base64 subscriptions from the clipboard.
- Fonts: Vazirmatn (Persian), Inter (Latin and numbers).

## Build
CI builds signed release APKs (`arm64-v8a`, `armeabi-v7a`, `universal`) and publishes them to GitHub Releases. Locally: `gradle :app:assembleRelease` (Gradle 8.11, JDK 17).

Release signing reads repo secrets `BOLTX_KEYSTORE_B64` (base64 PKCS#12, alias `boltx`) and `BOLTX_KEYSTORE_PASSWORD`.

## License
GPL-3.0. See `THIRD_PARTY_NOTICES.md` for bundled fonts and flags.
