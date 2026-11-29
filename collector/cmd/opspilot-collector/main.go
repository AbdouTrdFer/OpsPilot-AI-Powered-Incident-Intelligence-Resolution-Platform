package main

import (
	"context"
	"crypto/rand"
	"encoding/hex"
	"flag"
	"fmt"
	"log/slog"
	"os"
	"os/signal"
	"sync"
	"sync/atomic"
	"syscall"
	"time"

	"github.com/AbdouTrdFer/OpsPilot-AI-Powered-Incident-Intelligence-Resolution-Platform/collector/internal/client"
	"github.com/AbdouTrdFer/OpsPilot-AI-Powered-Incident-Intelligence-Resolution-Platform/collector/internal/config"
	"github.com/AbdouTrdFer/OpsPilot-AI-Powered-Incident-Intelligence-Resolution-Platform/collector/internal/probe"
	"github.com/AbdouTrdFer/OpsPilot-AI-Powered-Incident-Intelligence-Resolution-Platform/collector/internal/state"
)

func main() {
	path := flag.String("config", "config.json", "path to collector JSON config")
	flag.Parse()
	logger := slog.New(slog.NewJSONHandler(os.Stdout, nil))
	cfg, err := config.Load(*path)
	if err != nil {
		logger.Error("invalid configuration", "error", err)
		os.Exit(1)
	}
	key := os.Getenv("OPSPILOT_COLLECTOR_API_KEY")
	if key == "" {
		logger.Error("OPSPILOT_COLLECTOR_API_KEY is required")
		os.Exit(1)
	}
	ctx, stop := signal.NotifyContext(context.Background(), os.Interrupt, syscall.SIGTERM)
	defer stop()
	api := client.New(cfg.BackendURL, key)
	// Buffered channel bounds memory. Probe goroutines never wait for a slow backend.
	pending := make(chan client.Signal, 100)
	var dropped atomic.Uint64
	var workers sync.WaitGroup
	for _, target := range cfg.Targets {
		workers.Add(1)
		go func(t config.Target) {
			defer workers.Done()
			machine := state.New()
			ticker := time.NewTicker(time.Duration(t.IntervalSeconds) * time.Second)
			defer ticker.Stop()
			for {
				probeCtx, cancel := context.WithTimeout(ctx, time.Duration(t.TimeoutSeconds)*time.Second)
				result := probe.Run(probeCtx, t)
				cancel()
				if ctx.Err() != nil {
					return
				}
				if machine.Observe(result.OK) {
					kind := "PROBE_FAILURE"
					if machine.Level == state.OK {
						kind = "RECOVERY"
					}
					now := time.Now().UTC()
					id := randomID()
					s := client.Signal{
						ServiceID:      t.ServiceID,
						Source:         "opspilot-collector",
						Kind:           kind,
						DedupeKey:      t.Type + ":" + t.Name,
						ObservedAt:     now,
						Summary:        fmt.Sprintf("%s probe for %s is %s", t.Type, t.Name, machine.Level),
						Evidence:       map[string]any{"target": t.Address, "statusCode": result.StatusCode, "latencyMs": result.Latency.Milliseconds()},
						IdempotencyKey: id,
						RequestID:      id,
					}
					select {
					case pending <- s:
					default:
						dropped.Add(1)
						logger.Warn("signal queue full", "target", t.Name, "dropped_total", dropped.Load())
					}
				}
				select {
				case <-ctx.Done():
					return
				case <-ticker.C:
				}
			}
		}(target)
	}
	// Stop producers before closing the channel. A deadline bounds the final flush.
	go func() {
		workers.Wait()
		close(pending)
	}()
	var shutdownAt time.Time
	for s := range pending {
		if ctx.Err() != nil && shutdownAt.IsZero() {
			shutdownAt = time.Now().Add(5 * time.Second)
		}
		if !shutdownAt.IsZero() && time.Now().After(shutdownAt) {
			logger.Warn("shutdown flush deadline reached")
			break
		}
		deliveryCtx, cancel := context.WithTimeout(context.Background(), 12*time.Second)
		if !shutdownAt.IsZero() {
			cancel()
			deliveryCtx, cancel = context.WithDeadline(context.Background(), shutdownAt)
		}
		if err := api.Send(deliveryCtx, s); err != nil {
			logger.Error("signal delivery failed", "request_id", s.RequestID, "error", err)
		}
		cancel()
	}
}

func randomID() string {
	var b [16]byte
	if _, err := rand.Read(b[:]); err != nil {
		panic(err)
	}
	return hex.EncodeToString(b[:])
}
