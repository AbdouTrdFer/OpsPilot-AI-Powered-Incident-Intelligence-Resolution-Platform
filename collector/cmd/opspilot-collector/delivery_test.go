package main

import (
	"context"
	"errors"
	"io"
	"log/slog"
	"reflect"
	"testing"
	"time"

	"github.com/AbdouTrdFer/OpsPilot-AI-Powered-Incident-Intelligence-Resolution-Platform/collector/internal/client"
)

type scriptedSender struct {
	errors []error
	seen   []string
	called chan struct{}
}

func (s *scriptedSender) Send(_ context.Context, signal client.Signal) error {
	s.seen = append(s.seen, signal.IdempotencyKey)
	if s.called != nil {
		select {
		case s.called <- struct{}{}:
		default:
		}
	}
	if len(s.errors) == 0 {
		return nil
	}
	err := s.errors[0]
	s.errors = s.errors[1:]
	return err
}

func testLogger() *slog.Logger {
	return slog.New(slog.NewTextHandler(io.Discard, nil))
}

func TestDeliveryRetriesTransientFailureBeforeNextSignal(t *testing.T) {
	sender := &scriptedSender{errors: []error{errors.New("backend unavailable")}}
	pending := make(chan client.Signal, 2)
	pending <- client.Signal{IdempotencyKey: "first"}
	pending <- client.Signal{IdempotencyKey: "second"}
	close(pending)
	deliverPending(context.Background(), pending, sender, testLogger(), time.Millisecond)
	if want := []string{"first", "first", "second"}; !reflect.DeepEqual(sender.seen, want) {
		t.Fatalf("delivery order = %v, want %v", sender.seen, want)
	}
}

func TestDeliverySkipsPermanentRejection(t *testing.T) {
	sender := &scriptedSender{errors: []error{&client.RejectedError{StatusCode: 400}}}
	pending := make(chan client.Signal, 2)
	pending <- client.Signal{IdempotencyKey: "bad"}
	pending <- client.Signal{IdempotencyKey: "good"}
	close(pending)
	deliverPending(context.Background(), pending, sender, testLogger(), time.Millisecond)
	if want := []string{"bad", "good"}; !reflect.DeepEqual(sender.seen, want) {
		t.Fatalf("delivery order = %v, want %v", sender.seen, want)
	}
}

func TestDeliveryStopsDuringRetryOnCancellation(t *testing.T) {
	ctx, cancel := context.WithCancel(context.Background())
	defer cancel()
	sender := &scriptedSender{errors: []error{errors.New("backend unavailable")}, called: make(chan struct{}, 1)}
	pending := make(chan client.Signal, 1)
	pending <- client.Signal{IdempotencyKey: "waiting"}
	done := make(chan struct{})
	go func() {
		deliverPending(ctx, pending, sender, testLogger(), time.Second)
		close(done)
	}()
	select {
	case <-sender.called:
		cancel()
	case <-time.After(time.Second):
		t.Fatal("delivery did not attempt the signal")
	}
	select {
	case <-done:
	case <-time.After(time.Second):
		t.Fatal("delivery did not stop after cancellation")
	}
	if want := []string{"waiting"}; !reflect.DeepEqual(sender.seen, want) {
		t.Fatalf("delivery attempts = %v, want %v", sender.seen, want)
	}
}
