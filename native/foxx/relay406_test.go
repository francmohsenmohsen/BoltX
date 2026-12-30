package service

// BoltX: copied into the Arman core's internal/service by native/foxx/build.sh. Proves that a Mozilla
// auth/API call answered with HTTP 406 (Fastly's bot check) on the direct way is sent again through the
// user's relay, and that no challenge is solved on the way.

import (
	"io"
	"net/http"
	"net/http/httptest"
	"net/url"
	"strings"
	"sync/atomic"
	"testing"
)

func TestBoltXRelayOn406(t *testing.T) {
	var direct atomic.Int32
	origin := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		direct.Add(1)
		w.WriteHeader(http.StatusNotAcceptable)
	}))
	defer origin.Close()
	relay := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		body, _ := io.ReadAll(r.Body)
		io.WriteString(w, "relayed "+r.URL.Query().Get("url")+" "+string(body))
	}))
	defer relay.Close()
	base, _ := url.Parse(relay.URL + "/?secret=k")
	fb := &relayFallback{direct: &http.Transport{}, relay: &relayTransport{relay: base, base: relay.Client().Transport}}

	req, _ := http.NewRequest("POST", origin.URL+"/v1/account/login", strings.NewReader(`{"email":"x"}`))
	resp, err := fb.RoundTrip(req)
	if err != nil {
		t.Fatalf("406 did not fail over to the relay: %v", err)
	}
	b, _ := io.ReadAll(resp.Body)
	resp.Body.Close()
	if resp.StatusCode != 200 || !strings.HasPrefix(string(b), "relayed ") || !strings.Contains(string(b), `{"email":"x"}`) {
		t.Fatalf("expected the relay's answer with the same body, got %d %q", resp.StatusCode, b)
	}
	if direct.Load() != 1 {
		t.Fatalf("direct tried %d times, want 1 (no challenge solving, no retry loop)", direct.Load())
	}
}
