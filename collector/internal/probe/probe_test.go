package probe

import (
	"context"
	"net/http"
	"net/http/httptest"
	"testing"

	"github.com/AbdouTrdFer/OpsPilot-AI-Powered-Incident-Intelligence-Resolution-Platform/collector/internal/config"
)

func TestHTTPProbeStatus(t *testing.T) {
	server := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		w.WriteHeader(503)
	}))
	defer server.Close()
	target := config.Target{Type: "http", Address: server.URL, ExpectedStatus: 200}
	if got := Run(context.Background(), target); got.OK || got.StatusCode != 503 {
		t.Fatalf("unexpected result: %+v", got)
	}
}

func TestHTTPProbeDoesNotFollowRedirect(t *testing.T) {
	server := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		http.Redirect(w, r, "http://example.com", http.StatusFound)
	}))
	defer server.Close()
	target := config.Target{Type: "http", Address: server.URL, ExpectedStatus: 200}
	if got := Run(context.Background(), target); got.OK || got.StatusCode != 302 {
		t.Fatalf("unexpected result: %+v", got)
	}
}
