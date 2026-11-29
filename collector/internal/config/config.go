package config

import (
	"encoding/json"
	"errors"
	"fmt"
	"io"
	"net/url"
	"os"
	"strings"
)

// Target is an allow-listed probe destination. There is no runtime endpoint for adding targets.
type Target struct {
	Name            string `json:"name"`
	ServiceID       string `json:"service_id"`
	Type            string `json:"type"`
	Address         string `json:"address"`
	IntervalSeconds int    `json:"interval_seconds"`
	TimeoutSeconds  int    `json:"timeout_seconds"`
	ExpectedStatus  int    `json:"expected_status"`
}

type Config struct {
	BackendURL string   `json:"backend_url"`
	Targets    []Target `json:"targets"`
}

func Load(path string) (Config, error) {
	f, err := os.Open(path)
	if err != nil {
		return Config{}, err
	}
	defer f.Close()
	var cfg Config
	decoder := json.NewDecoder(f)
	decoder.DisallowUnknownFields()
	if err := decoder.Decode(&cfg); err != nil {
		return Config{}, fmt.Errorf("decode config: %w", err)
	}
	if decoder.Decode(new(any)) != io.EOF {
		return Config{}, errors.New("config must contain one JSON object")
	}
	return cfg, cfg.Validate()
}

func (c Config) Validate() error {
	u, err := url.Parse(c.BackendURL)
	if err != nil || u.Host == "" || (u.Scheme != "http" && u.Scheme != "https") || u.User != nil {
		return errors.New("backend_url must be an HTTP(S) URL without credentials")
	}
	if len(c.Targets) == 0 || len(c.Targets) > 100 {
		return errors.New("targets must contain 1 to 100 entries")
	}
	seen := make(map[string]bool)
	for _, t := range c.Targets {
		if strings.TrimSpace(t.Name) == "" || len(t.Name) > 100 || seen[t.Name] {
			return errors.New("target names must be nonempty, unique, and at most 100 characters")
		}
		seen[t.Name] = true
		if strings.TrimSpace(t.ServiceID) == "" {
			return fmt.Errorf("target %s needs service_id", t.Name)
		}
		if len(t.Address) > 2000 {
			return fmt.Errorf("target %s address is too long", t.Name)
		}
		if t.IntervalSeconds < 1 || t.TimeoutSeconds < 1 || t.TimeoutSeconds > t.IntervalSeconds {
			return fmt.Errorf("target %s needs positive interval and timeout <= interval", t.Name)
		}
		switch t.Type {
		case "http":
			u, err := url.Parse(t.Address)
			if err != nil || u.Host == "" || (u.Scheme != "http" && u.Scheme != "https") || u.User != nil {
				return fmt.Errorf("target %s needs an HTTP(S) address without credentials", t.Name)
			}
			if t.ExpectedStatus < 100 || t.ExpectedStatus > 599 {
				return fmt.Errorf("target %s needs expected_status between 100 and 599", t.Name)
			}
		case "tcp":
			if !strings.Contains(t.Address, ":") {
				return fmt.Errorf("target %s needs a host:port address", t.Name)
			}
		default:
			return fmt.Errorf("target %s has unsupported type %q", t.Name, t.Type)
		}
	}
	return nil
}
