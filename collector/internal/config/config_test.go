package config

import (
	"os"
	"path/filepath"
	"testing"
)

func TestValidateRejectsUnsafeAndDuplicateTargets(t *testing.T) {
	base := Config{BackendURL: "http://localhost:8080", Targets: []Target{{
		Name: "demo", ServiceID: "service-id", Type: "http", Address: "http://localhost:8081/health",
		IntervalSeconds: 10, TimeoutSeconds: 3, ExpectedStatus: 200,
	}}}
	if err := base.Validate(); err != nil {
		t.Fatalf("valid config rejected: %v", err)
	}
	duplicate := base
	duplicate.Targets = append([]Target(nil), base.Targets...)
	duplicate.Targets = append(duplicate.Targets, base.Targets[0])
	if err := duplicate.Validate(); err == nil {
		t.Fatal("duplicate target accepted")
	}
	unsafe := base
	unsafe.Targets = append([]Target(nil), base.Targets...)
	unsafe.Targets[0].Address = "file:///etc/passwd"
	if err := unsafe.Validate(); err == nil {
		t.Fatal("non-HTTP address accepted")
	}
}

func TestLoadRejectsUnknownFields(t *testing.T) {
	path := filepath.Join(t.TempDir(), "config.json")
	if err := os.WriteFile(path, []byte(`{"backend_url":"http://localhost:8080","targets":[],"api_key":"must-not-be-in-file"}`), 0600); err != nil {
		t.Fatal(err)
	}
	if _, err := Load(path); err == nil {
		t.Fatal("unknown field accepted")
	}
}
