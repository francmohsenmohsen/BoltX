// boltx-lantern: runs Lantern's own client core (getlantern/radiance, pinned by getlantern/lantern
// v11.0.1, GPL-3.0) headless, built with the `novpn` tag so the tunnel is a local SOCKS5/HTTP proxy
// that BoltX's hev-socks5-tunnel feeds. Free-tier sign-up is radiance's own: a new anonymous user is
// created with Lantern's backend exactly as the Lantern app does on first start.
//
// Output: one JSON object per line on stdout ({"event":...}) for the BoltX app.
package main

import (
	"context"
	"encoding/json"
	"flag"
	"fmt"
	"os"
	"os/signal"
	"sort"
	"syscall"
	"time"

	"github.com/getlantern/radiance/backend"
	"github.com/getlantern/radiance/common/settings"
)

func emit(event string, kv map[string]any) {
	if kv == nil {
		kv = map[string]any{}
	}
	kv["event"] = event
	b, _ := json.Marshal(kv)
	fmt.Println(string(b))
}

func main() {
	data := flag.String("data", "", "data directory")
	socks := flag.String("socks", "127.0.0.1:10810", "local SOCKS5/HTTP listen address")
	location := flag.String("location", "", "server tag to use (empty = Lantern's automatic choice)")
	adBlock := flag.Bool("ad-block", false, "Lantern ad blocking")
	smart := flag.Bool("smart-routing", false, "Lantern smart routing (only blocked sites through the proxy)")
	telemetry := flag.Bool("telemetry", false, "send Lantern telemetry")
	logLevel := flag.String("log-level", "info", "trace, debug, info, warn, error")
	locale := flag.String("locale", "fa_IR", "locale sent to Lantern's backend")
	listOnly := flag.Bool("list", false, "print the server list and exit")
	timeout := flag.Duration("timeout", 90*time.Second, "how long to wait for the first connection")
	flag.Parse()
	if *data == "" {
		emit("error", map[string]any{"msg": "-data is required"})
		os.Exit(2)
	}
	_ = os.Setenv("RADIANCE_SOCKS_ADDRESS", *socks)
	_ = os.MkdirAll(*data, 0o700)
	logDir := *data + "/logs"
	_ = os.MkdirAll(logDir, 0o700)

	ctx, cancel := signal.NotifyContext(context.Background(), os.Interrupt, syscall.SIGTERM)
	defer cancel()

	be, err := backend.NewLocalBackend(ctx, backend.Options{
		DataDir:          *data,
		LogDir:           logDir,
		LogLevel:         *logLevel,
		Locale:           *locale,
		TimeZone:         "Asia/Tehran",
		TelemetryConsent: *telemetry,
	})
	if err != nil {
		emit("error", map[string]any{"msg": "backend: " + err.Error()})
		os.Exit(1)
	}
	defer be.Close()
	_ = be.PatchSettings(settings.Settings{
		settings.AdBlockKey:      *adBlock,
		settings.SmartRoutingKey: *smart,
		settings.TelemetryKey:    *telemetry,
	})

	user, err := be.UserData()
	if err != nil {
		emit("error", map[string]any{"msg": "user data: " + err.Error()})
	}
	if user == nil {
		emit("status", map[string]any{"msg": "registering a free Lantern user"})
		if _, err := be.NewUser(ctx); err != nil {
			emit("error", map[string]any{"msg": "sign-up with Lantern failed: " + err.Error()})
			os.Exit(1)
		}
	}
	be.Start()

	if *listOnly {
		deadline := time.Now().Add(*timeout)
		for time.Now().Before(deadline) && len(be.AllServers()) == 0 {
			time.Sleep(time.Second)
		}
		printServers(be)
		return
	}

	cctx, ccancel := context.WithTimeout(ctx, *timeout)
	emit("status", map[string]any{"msg": "connecting"})
	err = be.ConnectVPN(cctx, *location)
	ccancel()
	if err != nil {
		emit("error", map[string]any{"msg": "connect: " + err.Error()})
		os.Exit(1)
	}
	emit("connected", map[string]any{"socks": *socks})
	go func() {
		time.Sleep(3 * time.Second)
		printServers(be)
	}()
	<-ctx.Done()
	_ = be.DisconnectVPN()
}

func printServers(be *backend.LocalBackend) {
	type row struct {
		Tag     string `json:"tag"`
		Country string `json:"country"`
		Code    string `json:"code"`
		City    string `json:"city"`
	}
	var list []row
	for _, s := range be.AllServers() {
		if s == nil || !s.IsLantern {
			continue
		}
		list = append(list, row{s.Tag, s.Location.Country, s.Location.CountryCode, s.Location.City})
	}
	sort.Slice(list, func(i, j int) bool { return list[i].Country+list[i].City < list[j].Country+list[j].City })
	emit("servers", map[string]any{"list": list})
}
