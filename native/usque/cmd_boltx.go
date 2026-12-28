package cmd

import (
	"log"

	"github.com/Diniboy1123/usque/api"
	"github.com/spf13/cobra"
)

func applyBoltXFlags(cmd *cobra.Command) {
	f := cmd.Flags()
	if s, _ := f.GetString("tls-frag"); s != "" {
		r, err := api.ParseIntRange(s)
		if err != nil {
			log.Fatalf("tls-frag: %v", err)
		}
		api.TLSFragLen = r
		iv, _ := f.GetString("tls-frag-interval")
		if api.TLSFragDelay, err = api.ParseIntRange(iv); err != nil {
			log.Fatalf("tls-frag-interval: %v", err)
		}
		log.Printf("TLS ClientHello fragmentation: %d-%d bytes, %d-%d ms", r.Min, r.Max, api.TLSFragDelay.Min, api.TLSFragDelay.Max)
	}
	api.QUICNoiseCount, _ = f.GetInt("quic-noise")
	api.QUICNoiseSize, _ = f.GetInt("quic-noise-size")
}
