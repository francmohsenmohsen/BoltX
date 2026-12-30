// BoltX patch for the Arman core (copied into core/internal/service by native/foxx/build.sh): runs the side
// WARP of boltx_side_proxy.go, and lets BoltX place the private dashboard on a port of its own range.
package service

import (
	"context"
	"net"
	"path/filepath"
	"time"

	"github.com/armanlife/arman-vpn-client/core/internal/logx"
	"github.com/armanlife/arman-vpn-client/core/internal/proxy"
	"github.com/armanlife/arman-vpn-client/core/internal/tun"
	"github.com/armanlife/arman-vpn-client/core/internal/warp"
)

// BoltXDashboardListen is where the private dashboard listens when that address is free ("" or a taken one:
// a free port the system picks, as before).
var BoltXDashboardListen string

func boltxDashboardListen() string {
	if a := BoltXDashboardListen; a != "" {
		if ln, err := net.Listen("tcp", a); err == nil {
			_ = ln.Close()
			return a
		}
		logx.Warn("BoltX: dashboard address taken, using a free port addr=%s", a)
	}
	return "127.0.0.1:0"
}

// boltxSide is BoltX's own WARP engine for the ports Mozilla does not connect to (its own folder, so it never
// shares an identity file with the core's engine).
var boltxSide = &warp.Engine{}

// boltxCoreHold: once the core's own WARP has carried the connections this long, the side engine stops (the
// core's WARP takes those ports then); it starts again when the core's WARP stops carrying.
const boltxCoreHold = 30 * time.Second

// BoltXRunSideWarp keeps the side WARP running while routing.warp_other_ports is on and the core's own WARP does
// not carry the connections, until stop is closed. onState gets each change: off, unavailable, starting, ready,
// core (the core's WARP carries those ports), error.
func BoltXRunSideWarp(stop <-chan struct{}, onState func(state, detail string)) {
	defer func() {
		proxy.BoltXSetSide(nil, nil)
		boltxSide.Stop()
	}()
	last := ""
	set := func(state, detail string) {
		if state == last {
			return
		}
		last = state
		logx.Info("BoltX other ports (not 80/443/8080/8443): %s %s", state, detail)
		onState(state, detail)
	}
	if !warp.Available() {
		set("unavailable", "the WARP engine is not part of this build; ports besides 80, 443, 8080 and 8443 cannot go out")
		<-stop
		return
	}
	tick := time.NewTicker(2 * time.Second)
	defer tick.Stop()
	var coreSince time.Time
	for {
		switch {
		case !proxy.BoltXOtherPortsOn():
			proxy.BoltXSetSide(nil, nil)
			boltxSide.Stop()
			coreSince = time.Time{}
			set("off", "routing.warp_other_ports is off")
		case proxy.BoltXCoreWarpCarries():
			if coreSince.IsZero() {
				coreSince = time.Now()
			}
			if time.Since(coreSince) > boltxCoreHold && boltxSide.Address() != "" {
				proxy.BoltXSetSide(nil, nil)
				boltxSide.Stop()
			}
			set("core", "the core's own WARP carries them")
		case warpDir == "":
			// The daemon has not loaded its config yet.
		default:
			coreSince = time.Time{}
			if boltxSide.Address() == "" {
				addr, err := boltxSide.StartWith(filepath.Join(filepath.Dir(warpDir), "warp-boltx-side"), "", "")
				if err != nil {
					proxy.BoltXSetSide(nil, nil)
					set("error", err.Error())
					break
				}
				proxy.BoltXSetSide(boltxSideDialer(addr), boltxSideUDPOpener(addr))
				last = "" // a new engine: report starting again
				set("starting", "socks="+addr)
			} else if boltxSide.Ready() {
				set("ready", "socks="+boltxSide.Address())
			}
		}
		select {
		case <-stop:
			return
		case <-tick.C:
		}
	}
}

func boltxWaitSide(ctx context.Context) {
	w, cancel := context.WithTimeout(ctx, warpTunnelHold)
	defer cancel()
	_ = boltxSide.WaitReady(w)
}

func boltxSideDialer(addr string) func(ctx context.Context, network, target string) (net.Conn, error) {
	dial := socksDial(addr)
	return func(ctx context.Context, network, target string) (net.Conn, error) {
		boltxWaitSide(ctx)
		return dial(ctx, network, target)
	}
}

func boltxSideUDPOpener(addr string) func(ctx context.Context, authority string) (proxy.UDPTunnel, error) {
	return func(ctx context.Context, authority string) (proxy.UDPTunnel, error) {
		boltxWaitSide(ctx)
		assoc, err := tun.SOCKS5Associate(ctx, addr, "", "")
		if err != nil {
			return nil, err
		}
		return &warpUDPTunnel{assoc: assoc, target: authority}, nil
	}
}
