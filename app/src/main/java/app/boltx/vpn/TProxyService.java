package app.boltx.vpn;

/**
 * JNI bridge to hev-socks5-tunnel (MIT, https://github.com/heiher/hev-socks5-tunnel), built by
 * scripts/fetch-natives.sh with PKGNAME=app/boltx/vpn. Moves packets between the TUN fd and a local SOCKS5 port.
 */
public final class TProxyService {
    private TProxyService() {}

    static {
        System.loadLibrary("hev-socks5-tunnel");
    }

    public static native boolean TProxyStartService(String configPath, int fd);

    public static native boolean TProxyStopService();

    public static native boolean TProxyIsRunning();

    /** [tx packets, tx bytes, rx packets, rx bytes]. */
    public static native long[] TProxyGetStats();
}
