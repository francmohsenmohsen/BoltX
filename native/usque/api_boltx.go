// BoltX additions to usque (MIT): optional TLS ClientHello record fragmentation for the HTTP/2
// transport and STUN-looking datagrams sent ahead of QUIC for the HTTP/3 transport.
package api

import (
	"crypto/rand"
	"encoding/binary"
	"fmt"
	mrand "math/rand/v2"
	"net"
	"strconv"
	"strings"
	"sync"
	"time"
)

// IntRange is an inclusive [Min, Max] range parsed from "a-b" or "a".
type IntRange struct{ Min, Max int }

func ParseIntRange(s string) (IntRange, error) {
	s = strings.TrimSpace(s)
	if s == "" {
		return IntRange{}, nil
	}
	a, b, ok := strings.Cut(s, "-")
	lo, err := strconv.Atoi(strings.TrimSpace(a))
	if err != nil {
		return IntRange{}, fmt.Errorf("bad range %q", s)
	}
	hi := lo
	if ok {
		if hi, err = strconv.Atoi(strings.TrimSpace(b)); err != nil {
			return IntRange{}, fmt.Errorf("bad range %q", s)
		}
	}
	if lo < 0 || hi < lo {
		return IntRange{}, fmt.Errorf("bad range %q", s)
	}
	return IntRange{lo, hi}, nil
}

func (r IntRange) pick() int {
	if r.Max <= r.Min {
		return r.Min
	}
	return r.Min + mrand.IntN(r.Max-r.Min+1)
}

// TLSFragLen, when Max > 0, splits the HTTP/2 transport's TLS handshake records into records of
// this many bytes; TLSFragDelay (milliseconds) is waited between them.
var (
	TLSFragLen   IntRange
	TLSFragDelay IntRange
)

// QUICNoiseCount STUN binding requests (QUICNoiseSize bytes each) are sent to the endpoint from the
// QUIC socket before the QUIC handshake, so the flow starts like a WebRTC call.
var (
	QUICNoiseCount int
	QUICNoiseSize  = 96
)

type fragConn struct {
	net.Conn
	mu   sync.Mutex
	done bool
}

func wrapFrag(c net.Conn) net.Conn {
	if TLSFragLen.Max <= 0 {
		return c
	}
	return &fragConn{Conn: c}
}

func (f *fragConn) Write(b []byte) (int, error) {
	f.mu.Lock()
	defer f.mu.Unlock()
	if f.done || len(b) < 5 || b[0] != 0x16 {
		f.done = true
		return f.Conn.Write(b)
	}
	f.done = true
	n := 0
	for len(b)-n >= 5 && b[n] == 0x16 {
		recLen := int(binary.BigEndian.Uint16(b[n+3 : n+5]))
		if n+5+recLen > len(b) {
			break
		}
		ver := b[n+1 : n+3]
		body := b[n+5 : n+5+recLen]
		for len(body) > 0 {
			sz := TLSFragLen.pick()
			if sz < 1 {
				sz = 1
			}
			if sz > len(body) {
				sz = len(body)
			}
			rec := make([]byte, 5+sz)
			rec[0] = 0x16
			copy(rec[1:3], ver)
			binary.BigEndian.PutUint16(rec[3:5], uint16(sz))
			copy(rec[5:], body[:sz])
			if _, err := f.Conn.Write(rec); err != nil {
				return n, err
			}
			body = body[sz:]
			if len(body) > 0 {
				if d := TLSFragDelay.pick(); d > 0 {
					time.Sleep(time.Duration(d) * time.Millisecond)
				}
			}
		}
		n += 5 + recLen
	}
	if n < len(b) {
		m, err := f.Conn.Write(b[n:])
		return n + m, err
	}
	return n, nil
}

// sendQUICNoise writes STUN binding requests (RFC 5389 header + PADDING attribute) to the endpoint.
func sendQUICNoise(c *net.UDPConn, to *net.UDPAddr) {
	for i := 0; i < QUICNoiseCount; i++ {
		size := QUICNoiseSize
		if size < 20 {
			size = 20
		}
		pkt := make([]byte, size)
		binary.BigEndian.PutUint16(pkt[0:2], 0x0001)
		binary.BigEndian.PutUint32(pkt[4:8], 0x2112A442)
		_, _ = rand.Read(pkt[8:20])
		if attr := size - 20; attr >= 4 {
			binary.BigEndian.PutUint16(pkt[20:22], 0x0026)
			binary.BigEndian.PutUint16(pkt[22:24], uint16(attr-4))
			binary.BigEndian.PutUint16(pkt[2:4], uint16(attr))
		}
		_, _ = c.WriteToUDP(pkt, to)
		time.Sleep(10 * time.Millisecond)
	}
}
