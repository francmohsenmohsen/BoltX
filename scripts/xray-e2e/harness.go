// End-to-end harness for scripts/xray-e2e.sh: runs a config through libv2ray (StartLoop / MeasureOutboundDelay).
package main

import (
	"fmt"
	"os"
	"time"

	libv2ray "github.com/2dust/AndroidLibXrayLite"
)

type cb struct{}

func (cb) Startup() int                 { return 0 }
func (cb) Shutdown() int                { return 0 }
func (cb) OnEmitStatus(int, string) int { return 0 }

func main() {
	libv2ray.InitCoreEnv(os.Args[2], "")
	b, _ := os.ReadFile(os.Args[3])
	switch os.Args[1] {
	case "delay":
		d, err := libv2ray.MeasureOutboundDelay(string(b), os.Args[4])
		fmt.Println("delay", d, err)
	case "check":
		c := libv2ray.NewCoreController(cb{})
		if err := c.StartLoop(string(b), 0); err != nil {
			fmt.Println("START FAILED:", err)
			os.Exit(1)
		}
		time.Sleep(500 * time.Millisecond)
		c.StopLoop()
		fmt.Println("START OK")
	case "run":
		c := libv2ray.NewCoreController(cb{})
		if err := c.StartLoop(string(b), 0); err != nil {
			fmt.Println("START FAILED:", err)
			os.Exit(1)
		}
		fmt.Println("started")
		time.Sleep(time.Hour)
	}
}
