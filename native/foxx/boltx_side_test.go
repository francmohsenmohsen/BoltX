// BoltX: routing decision for the ports Mozilla's proxy does not connect to (copied into core/internal/proxy).
package proxy

import (
	"context"
	"errors"
	"net"
	"testing"
)

func TestBoltXOtherPortRoute(t *testing.T) {
	t.Cleanup(func() { BoltXSetSide(nil, nil); SetWarpDial(nil); SetWarpUDP(nil, false); SetWarpOtherPorts(true) })
	SetWarpOtherPorts(true)
	SetWarpDial(nil)
	BoltXSetSide(nil, nil)
	if got := BoltXOtherPortRoute("1.1.1.1", "853"); got != "none" {
		t.Fatalf("853 with no WARP: got %q, want none", got)
	}
	side := func(ctx context.Context, network, address string) (net.Conn, error) { return nil, errors.New("side") }
	sideUDP := func(ctx context.Context, authority string) (UDPTunnel, error) { return nil, errors.New("side-udp") }
	BoltXSetSide(side, sideUDP)
	cases := map[string]string{
		"443": "mozilla", "80": "mozilla", "8080": "mozilla", "8443": "mozilla",
		"853": "warp", "5222": "warp", "8883": "warp", "5223": "warp", "53": "dns",
	}
	for port, want := range cases {
		if got := BoltXOtherPortRoute("example.com", port); got != want {
			t.Errorf("port %s: got %q, want %q", port, got, want)
		}
	}
	// Google's push server (5228) has its own way (direct first, then Mozilla on 443).
	if got := BoltXOtherPortRoute("mtalk.google.com", "5228"); got != "mozilla" {
		t.Errorf("FCM 5228: got %q, want mozilla (core's push route)", got)
	}
	// The side WARP's dialer is used while the core's WARP does not carry...
	if d := boltxOtherDial(); d == nil {
		t.Fatal("no dialer with the side WARP set")
	} else if _, err := (*d)(context.Background(), "tcp", "x:853"); err == nil || err.Error() != "side" {
		t.Fatalf("expected the side dialer, got %v", err)
	}
	// ...and the core's own WARP wins while it carries.
	SetWarpDial(func(ctx context.Context, network, address string) (net.Conn, error) { return nil, errors.New("core") })
	if _, err := (*boltxOtherDial())(context.Background(), "tcp", "x:853"); err == nil || err.Error() != "core" {
		t.Fatalf("expected the core's WARP dialer, got %v", err)
	}
	SetWarpDial(nil)
	// UDP: side WARP for ports Mozilla does not carry, never for DNS or carried ports.
	if boltxSideUDPFor("853") == nil || boltxSideUDPFor("5222") == nil {
		t.Error("UDP 853/5222 should use the side WARP")
	}
	for _, p := range []string{"53", "443", "3478", "50000"} {
		if boltxSideUDPFor(p) != nil {
			t.Errorf("UDP %s should not use the side WARP", p)
		}
	}
	// Switched off: nothing goes through WARP.
	SetWarpOtherPorts(false)
	if got := BoltXOtherPortRoute("example.com", "853"); got != "none" {
		t.Errorf("off: got %q, want none", got)
	}
	if boltxSideUDPFor("853") != nil {
		t.Error("off: UDP 853 should not use the side WARP")
	}
}
