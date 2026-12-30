// BoltX patch for the Arman core (copied into core/internal/proxy by native/foxx/build.sh).
//
// Mozilla's proxy connects only to TCP 80, 443, 8080 and 8443 (and UDP 80, 443, 3478, 8080, 8443,
// 49152-65534). The core already sends the other ports through its own WARP, but only while that WARP carries
// the connections to Mozilla. BoltX adds a "side" WARP for those ports alone (routing.warp_other_ports, shown in
// BoltX as «پورت‌های غیر از وب از WARP»): DNS over TLS (853), XMPP/WhatsApp (5222), MQTT (8883) and the like then
// go out through Cloudflare WARP while everything else keeps going through Mozilla.
package proxy

import (
	"context"
	"net"
	"sync/atomic"
)

type boltxDialFunc = func(ctx context.Context, network, address string) (net.Conn, error)
type boltxUDPFunc = func(ctx context.Context, authority string) (UDPTunnel, error)

var (
	boltxSideDial atomic.Pointer[boltxDialFunc]
	boltxSideUDP  atomic.Pointer[boltxUDPFunc]
)

// BoltXSetSide sets (or clears, with nil) the side WARP's TCP dialer and UDP opener.
func BoltXSetSide(dial boltxDialFunc, udp boltxUDPFunc) {
	if dial == nil {
		boltxSideDial.Store(nil)
	} else {
		boltxSideDial.Store(&dial)
	}
	if udp == nil {
		boltxSideUDP.Store(nil)
	} else {
		boltxSideUDP.Store(&udp)
	}
}

// BoltXOtherPortsOn reports routing.warp_other_ports.
func BoltXOtherPortsOn() bool { return !warpOtherPortsOff.Load() }

// BoltXCoreWarpCarries reports whether the core's own WARP carries the connections now.
func BoltXCoreWarpCarries() bool { return warpDial.Load() != nil }

// boltxOtherDial is the dialer for a TCP port Mozilla does not connect to: the core's own WARP while it
// carries the connections, else BoltX's side WARP; nil when neither runs.
func boltxOtherDial() *boltxDialFunc {
	if d := warpDial.Load(); d != nil {
		return d
	}
	return boltxSideDial.Load()
}

// BoltXOtherPortRoute names how a TCP connection to port goes: "mozilla" (a port Mozilla connects to, or one
// the core carries another way), "dns" (port 53, answered by the core), "warp" (through WARP), or "none"
// (no WARP runs, or warp_other_ports is off: it cannot go out).
func BoltXOtherPortRoute(host, port string) string {
	switch {
	case port == DNSPort:
		return "dns"
	case Carried(host, port):
		return "mozilla"
	case warpOtherPortsOff.Load() || boltxOtherDial() == nil:
		return "none"
	default:
		return "warp"
	}
}

// boltxSideUDPFor is the side WARP's UDP opener for port, when the core's own WARP does not carry UDP and
// Mozilla does not carry this port; nil otherwise.
func boltxSideUDPFor(port string) *boltxUDPFunc {
	if warpUDP.Load() != nil || warpOtherPortsOff.Load() || port == DNSPort || UDPPortAllowed(port) {
		return nil
	}
	return boltxSideUDP.Load()
}
