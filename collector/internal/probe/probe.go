package probe

import (
	"context"
	"net"
	"net/http"
	"time"

	"github.com/AbdouTrdFer/OpsPilot-AI-Powered-Incident-Intelligence-Resolution-Platform/collector/internal/config"
)

type Result struct {
	OK         bool
	StatusCode int
	Latency    time.Duration
}

// Run uses the caller's context so shutdown and each target's timeout cancel the same I/O.
func Run(ctx context.Context, target config.Target) Result {
	start := time.Now()
	result := Result{}
	if target.Type == "tcp" {
		conn, err := (&net.Dialer{}).DialContext(ctx, "tcp", target.Address)
		if err == nil {
			result.OK = true
			conn.Close()
		}
	} else {
		req, err := http.NewRequestWithContext(ctx, http.MethodGet, target.Address, nil)
		if err == nil {
			// A client created here has no shared mutable state and cannot follow a redirect
			// to a destination outside the configured allow-list.
			client := &http.Client{CheckRedirect: func(*http.Request, []*http.Request) error { return http.ErrUseLastResponse }}
			resp, err := client.Do(req)
			if err == nil {
				result.StatusCode = resp.StatusCode
				result.OK = resp.StatusCode == target.ExpectedStatus
				resp.Body.Close()
			}
		}
	}
	result.Latency = time.Since(start)
	return result
}
