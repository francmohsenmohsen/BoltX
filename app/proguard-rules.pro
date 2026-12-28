# BoltX
# JNI entry points (hev-socks5-tunnel registers natives on this class by name).
-keep class app.boltx.vpn.TProxyService { *; }
# gomobile bindings (Xray): Go calls back into these by name.
-keep class libv2ray.** { *; }
-keep class go.** { *; }
-dontwarn libv2ray.**
-dontwarn go.**
