package client

import (
	"bytes"
	"context"
	"encoding/json"
	"errors"
	"fmt"
	"io"
	"math/rand"
	"net/http"
	"strings"
	"time"
)

type Signal struct {
	ServiceID      string         `json:"serviceId"`
	Source         string         `json:"source"`
	Kind           string         `json:"kind"`
	DedupeKey      string         `json:"dedupeKey"`
	ObservedAt     time.Time      `json:"observedAt"`
	Summary        string         `json:"summary"`
	Evidence       map[string]any `json:"evidence"`
	IdempotencyKey string         `json:"-"`
	RequestID      string         `json:"-"`
}

type Client struct {
	endpoint string
	key      string
	http     *http.Client
}

// RejectedError means the backend rejected this signal permanently.
// Retrying the same payload would block later signals in the collector queue.
type RejectedError struct {
	StatusCode int
}

func (e *RejectedError) Error() string {
	return fmt.Sprintf("signal rejected with HTTP %d", e.StatusCode)
}

func New(baseURL, key string) *Client {
	return &Client{endpoint: strings.TrimRight(baseURL, "/") + "/api/v1/signals", key: key,
		http: &http.Client{Timeout: 5 * time.Second, CheckRedirect: func(*http.Request, []*http.Request) error { return http.ErrUseLastResponse }}}
}

// Send retries transient failures with the same keys, so a replay cannot create a second event.
func (c *Client) Send(ctx context.Context, signal Signal) error {
	body, err := json.Marshal(signal)
	if err != nil {
		return err
	}
	for attempt := 0; attempt < 3; attempt++ {
		req, err := http.NewRequestWithContext(ctx, http.MethodPost, c.endpoint, bytes.NewReader(body))
		if err != nil {
			return err
		}
		req.Header.Set("Content-Type", "application/json")
		req.Header.Set("X-API-Key", c.key)
		req.Header.Set("Idempotency-Key", signal.IdempotencyKey)
		req.Header.Set("X-Request-Id", signal.RequestID)
		resp, err := c.http.Do(req)
		if err == nil {
			io.Copy(io.Discard, io.LimitReader(resp.Body, 4096))
			resp.Body.Close()
			if resp.StatusCode == http.StatusAccepted {
				return nil
			}
			if resp.StatusCode < 500 && resp.StatusCode != http.StatusRequestTimeout && resp.StatusCode != http.StatusTooManyRequests {
				return &RejectedError{StatusCode: resp.StatusCode}
			}
		} else if ctx.Err() != nil {
			return ctx.Err()
		}
		if attempt == 2 {
			break
		}
		// A small random component prevents many collectors from retrying together.
		delay := time.Duration(1<<attempt)*time.Second + time.Duration(rand.Intn(250))*time.Millisecond
		select {
		case <-ctx.Done():
			return ctx.Err()
		case <-time.After(delay):
		}
	}
	return errors.New("signal delivery failed after three attempts")
}
