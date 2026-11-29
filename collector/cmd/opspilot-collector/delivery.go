package main

import (
	"context"
	"errors"
	"log/slog"
	"time"

	"github.com/AbdouTrdFer/OpsPilot-AI-Powered-Incident-Intelligence-Resolution-Platform/collector/internal/client"
)

type signalSender interface {
	Send(context.Context, client.Signal) error
}

// deliverPending keeps the oldest signal until it succeeds or is rejected.
// This preserves transition order and reuses its idempotency key on every retry.
func deliverPending(ctx context.Context, pending <-chan client.Signal, sender signalSender, logger *slog.Logger, retryDelay time.Duration) {
	for {
		if ctx.Err() != nil {
			return
		}
		var signal client.Signal
		var ok bool
		select {
		case <-ctx.Done():
			return
		case signal, ok = <-pending:
			if !ok {
				return
			}
		}
		for ctx.Err() == nil {
			err := sender.Send(ctx, signal)
			if err == nil {
				break
			}
			var rejected *client.RejectedError
			if errors.As(err, &rejected) {
				logger.Error("signal permanently rejected", "request_id", signal.RequestID, "status_code", rejected.StatusCode)
				break
			}
			if ctx.Err() != nil {
				return
			}
			logger.Warn("signal delivery failed; retrying", "request_id", signal.RequestID, "error", err)
			select {
			case <-ctx.Done():
				return
			case <-time.After(retryDelay):
			}
		}
	}
}
