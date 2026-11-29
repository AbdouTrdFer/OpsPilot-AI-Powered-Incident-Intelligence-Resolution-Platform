package client

import (
	"context"
	"errors"
	"net/http"
	"net/http/httptest"
	"sync/atomic"
	"testing"
	"time"
)

func TestSendHeadersAndNoRetryOnBadRequest(t *testing.T) {
	var calls atomic.Int32
	server := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		calls.Add(1)
		if r.Header.Get("X-API-Key") != "test-key" || r.Header.Get("Idempotency-Key") != "same-key" || r.Header.Get("X-Request-Id") != "request-1" {
			t.Error("missing delivery headers")
		}
		w.WriteHeader(400)
	}))
	defer server.Close()
	s := Signal{ServiceID: "id", Kind: "PROBE_FAILURE", ObservedAt: time.Now(), IdempotencyKey: "same-key", RequestID: "request-1"}
	var rejected *RejectedError
	if err := New(server.URL, "test-key").Send(context.Background(), s); !errors.As(err, &rejected) || rejected.StatusCode != 400 {
		t.Fatalf("expected HTTP 400 rejection, got %v", err)
	}
	if calls.Load() != 1 {
		t.Fatalf("got %d calls, want one", calls.Load())
	}
}

func TestSendRetriesServerErrorWithSameIdempotencyKey(t *testing.T) {
	var calls atomic.Int32
	server := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		n := calls.Add(1)
		if r.Header.Get("Idempotency-Key") != "stable-key" {
			t.Error("idempotency key changed between attempts")
		}
		if n == 1 {
			w.WriteHeader(http.StatusServiceUnavailable)
			return
		}
		w.WriteHeader(http.StatusAccepted)
	}))
	defer server.Close()
	s := Signal{ServiceID: "id", Kind: "PROBE_FAILURE", ObservedAt: time.Now(), IdempotencyKey: "stable-key", RequestID: "request-2"}
	if err := New(server.URL, "test-key").Send(context.Background(), s); err != nil {
		t.Fatalf("delivery failed after transient server error: %v", err)
	}
	if calls.Load() != 2 {
		t.Fatalf("got %d calls, want two", calls.Load())
	}
}

func TestSendRetriesRateLimit(t *testing.T) {
	var calls atomic.Int32
	server := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		if calls.Add(1) == 1 {
			w.WriteHeader(http.StatusTooManyRequests)
			return
		}
		w.WriteHeader(http.StatusAccepted)
	}))
	defer server.Close()
	s := Signal{ServiceID: "id", Kind: "PROBE_FAILURE", ObservedAt: time.Now(), IdempotencyKey: "rate-limited", RequestID: "request-3"}
	if err := New(server.URL, "test-key").Send(context.Background(), s); err != nil {
		t.Fatalf("delivery failed after rate limit: %v", err)
	}
	if calls.Load() != 2 {
		t.Fatalf("got %d calls, want two", calls.Load())
	}
}
