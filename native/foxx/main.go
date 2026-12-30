// BoltX launcher for the Arman VPN core (github.com/armanlife/arman-vpn-client, core/, GPL-3.0): the core's
// own Android entry points (core/mobile: Android CA roots, seccomp/pidfd guards, private dashboard protected by
// the local token) run headless. One JSON line per state change on stdout; stdin EOF or a signal stops it.
package main

import (
	"bufio"
	"encoding/json"
	"flag"
	"fmt"
	"os"
	"os/signal"
	"syscall"
	"time"

	"github.com/armanlife/arman-vpn-client/core/internal/config"
	"github.com/armanlife/arman-vpn-client/core/internal/service"
	"github.com/armanlife/arman-vpn-client/core/mobile"
)

// setListen points the core's SOCKS5 listener at addr (BoltX feeds it into Xray -> TUN). upstream, when not
// "-", becomes network.upstream_proxy (a SOCKS5 port of another BoltX core, such as WARP, for networks that block
// Mozilla); clearIf removes an upstream BoltX itself set earlier, never one the user typed in the panel.
func setListen(dir, addr, upstream, clearIf string) error {
	paths, err := service.ResolveDataPaths(dir)
	if err != nil {
		return err
	}
	cfg, _, err := config.Load(paths.Config)
	if err != nil {
		return err
	}
	cfg.Proxy.Listen = addr
	if upstream != "-" {
		cfg.Network.UpstreamProxy = upstream
		cfg.Network.UpstreamProxyType = "socks5"
	} else if clearIf != "" && cfg.Network.UpstreamProxy == clearIf {
		cfg.Network.UpstreamProxy = ""
		cfg.Network.UpstreamProxyType = ""
	}
	return config.Save(paths.Config, cfg)
}

func emit(m map[string]any) {
	b, _ := json.Marshal(m)
	fmt.Println(string(b))
}

func main() {
	data := flag.String("data", "", "data folder")
	warp := flag.String("warp-engine", "", "path of the WARP engine (libaether.so), optional")
	off := flag.Bool("off", false, "start with the proxy off (dashboard only)")
	listen := flag.String("socks", "127.0.0.1:10850", "local SOCKS5 address")
	upstream := flag.String("upstream", "-", "upstream SOCKS5 host:port for Mozilla's servers and APIs (\"-\" keeps the config's)")
	clearIf := flag.String("clear-upstream-if", "", "remove the config's upstream if it is this one")
	flag.Parse()
	if err := setListen(*data, *listen, *upstream, *clearIf); err != nil {
		emit(map[string]any{"event": "error", "msg": "config: " + err.Error()})
	}
	if *warp != "" {
		mobile.SetWarpEngine(*warp)
	}
	if err := mobile.Start(*data, !*off); err != nil {
		emit(map[string]any{"event": "error", "msg": err.Error()})
		os.Exit(1)
	}
	stop := make(chan struct{}, 1)
	go func() {
		r := bufio.NewReader(os.Stdin)
		for {
			if _, err := r.ReadByte(); err != nil {
				stop <- struct{}{}
				return
			}
		}
	}()
	sig := make(chan os.Signal, 1)
	signal.Notify(sig, syscall.SIGTERM, syscall.SIGINT)
	last := ""
	t := time.NewTicker(500 * time.Millisecond)
	defer t.Stop()
	for {
		select {
		case <-stop:
			mobile.Stop()
			return
		case <-sig:
			mobile.Stop()
			return
		case <-t.C:
			if !mobile.Running() {
				emit(map[string]any{"event": "exit", "msg": mobile.LastError()})
				os.Exit(2)
			}
			m := map[string]any{"event": "status", "dashboard": mobile.DashboardAddress(), "proxy": mobile.ProxyAddress(),
				"error": mobile.LastError(), "exit": mobile.ExitCountry()}
			b, _ := json.Marshal(m)
			if s := string(b); s != last {
				last = s
				fmt.Println(s)
			}
		}
	}
}
