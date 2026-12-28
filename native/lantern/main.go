// boltx-lantern: Lantern's open-source client core (getlantern/radiance, GPL-3.0) run headless with the
// `novpn` tag: no TUN, one mixed SOCKS5/HTTP listener on loopback that BoltX feeds from its own TUN.
//
// Ported from the launcher of the user's Zhian app (Aether Mobile base, GPL-3.0), whose Lantern connects
// on the target network: same radiance pin, same Android patches (no interface auto-detect, no netlink
// monitor), explicit resolvers for lookups made outside sing-box, a stable device ID, and retries with
// backoff for sign-up and connect instead of giving up on the first error.
//
// Output: one JSON object per line on stdout ({"event": ...}) for the BoltX app.
package main

import (
	"context"
	"crypto/rand"
	"encoding/hex"
	"encoding/json"
	"flag"
	"fmt"
	"io"
	"net"
	"os"
	"os/signal"
	"path/filepath"
	"sort"
	"strings"
	"sync/atomic"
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

func status(msg string) { emit("status", map[string]any{"msg": msg}) }

// installResolver makes Go's own lookups (outside sing-box) use these servers: a binary on Android has
// no /etc/resolv.conf.
func installResolver(raw string) {
	var servers []string
	for _, s := range strings.Split(raw, ",") {
		s = strings.TrimSpace(s)
		if s == "" {
			continue
		}
		if _, _, err := net.SplitHostPort(s); err != nil {
			s = net.JoinHostPort(s, "53")
		}
		servers = append(servers, s)
	}
	if len(servers) == 0 {
		return
	}
	var next atomic.Uint32
	net.DefaultResolver = &net.Resolver{
		PreferGo: true,
		Dial: func(ctx context.Context, network, _ string) (net.Conn, error) {
			d := net.Dialer{Timeout: 4 * time.Second}
			i := int(next.Add(1)) % len(servers)
			return d.DialContext(ctx, network, servers[i])
		},
	}
}

func deviceID(dataDir string) string {
	path := filepath.Join(dataDir, "boltx-device-id")
	if b, err := os.ReadFile(path); err == nil {
		if id := strings.TrimSpace(string(b)); len(id) >= 16 {
			return id
		}
	}
	var buf [16]byte
	if _, err := rand.Read(buf[:]); err != nil {
		return ""
	}
	id := hex.EncodeToString(buf[:])
	_ = os.WriteFile(path, []byte(id), 0o600)
	return id
}

func sleep(ctx context.Context, d time.Duration) bool {
	t := time.NewTimer(d)
	defer t.Stop()
	select {
	case <-ctx.Done():
		return false
	case <-t.C:
		return true
	}
}

func main() {
	data := flag.String("data", "", "data directory (required)")
	socks := flag.String("socks", "127.0.0.1:10810", "loopback address of the mixed SOCKS5/HTTP listener")
	location := flag.String("location", "", "server tag to use (empty = Lantern's automatic choice)")
	adBlock := flag.Bool("ad-block", false, "Lantern ad blocking")
	smart := flag.Bool("smart-routing", false, "Lantern smart routing (only blocked sites through the proxy)")
	telemetry := flag.Bool("telemetry", false, "send Lantern telemetry")
	logLevel := flag.String("log-level", "info", "radiance log level")
	locale := flag.String("locale", "fa-IR", "locale reported to Lantern (picks its fronts for this country)")
	dns := flag.String("dns", "", "comma-separated resolvers for lookups made outside sing-box")
	watchStdin := flag.Bool("watch-stdin", false, "exit when stdin is closed (the parent died)")
	_ = flag.Duration("timeout", 0, "unused; kept for older callers")
	flag.Parse()

	host, _, err := net.SplitHostPort(*socks)
	if err != nil || net.ParseIP(host) == nil || !net.ParseIP(host).IsLoopback() {
		emit("error", map[string]any{"msg": "-socks must be a loopback ip:port"})
		os.Exit(2)
	}
	if *data == "" {
		emit("error", map[string]any{"msg": "-data is required"})
		os.Exit(2)
	}
	logDir := filepath.Join(*data, "logs")
	for _, d := range []string{*data, logDir} {
		if err := os.MkdirAll(d, 0o700); err != nil {
			emit("error", map[string]any{"msg": err.Error()})
			os.Exit(2)
		}
	}
	_ = os.Setenv("RADIANCE_SOCKS_ADDRESS", *socks)
	_ = os.Setenv("RADIANCE_DISABLE_STDOUT_LOG", "true")
	if *dns != "" {
		installResolver(*dns)
		status("resolvers " + *dns)
	}

	ctx, stop := signal.NotifyContext(context.Background(), os.Interrupt, syscall.SIGTERM)
	defer stop()
	if *watchStdin {
		go func() {
			_, _ = io.Copy(io.Discard, os.Stdin)
			stop()
		}()
	}

	status("starting core")
	be, err := backend.NewLocalBackend(ctx, backend.Options{
		DataDir:                  *data,
		LogDir:                   logDir,
		LogLevel:                 *logLevel,
		Locale:                   *locale,
		TimeZone:                 "Asia/Tehran",
		DeviceID:                 deviceID(*data),
		TelemetryConsent:         *telemetry,
		PreserveTelemetryConsent: false,
	})
	if err != nil {
		emit("error", map[string]any{"msg": "backend: " + err.Error()})
		os.Exit(1)
	}
	defer be.Close()
	if err := be.PatchSettings(settings.Settings{
		settings.AdBlockKey:      *adBlock,
		settings.SmartRoutingKey: *smart,
		settings.TelemetryKey:    *telemetry,
	}); err != nil {
		status("settings: " + err.Error())
	}

	backoff := 2 * time.Second
	for {
		user, err := be.UserData()
		if err == nil && user != nil {
			break
		}
		status("registering a free Lantern user")
		if _, err = be.NewUser(ctx); err == nil {
			status("free user registered")
			break
		}
		status(fmt.Sprintf("sign-up failed, retrying in %s: %v", backoff, err))
		if !sleep(ctx, backoff) {
			return
		}
		if backoff < 30*time.Second {
			backoff *= 2
		}
	}

	be.Start()

	backoff = 2 * time.Second
	for {
		status("connecting")
		err := be.ConnectVPN(ctx, *location)
		if err == nil {
			break
		}
		if ctx.Err() != nil {
			return
		}
		status(fmt.Sprintf("connect failed, retrying in %s: %v", backoff, err))
		if !sleep(ctx, backoff) {
			return
		}
		if backoff < 30*time.Second {
			backoff *= 2
		}
	}
	emit("connected", map[string]any{"socks": *socks})
	go func() {
		if sleep(ctx, 3*time.Second) {
			printServers(be)
		}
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
