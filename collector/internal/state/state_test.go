package state

import "testing"

func TestTransitions(t *testing.T) {
	m := New()
	cases := []struct {
		success bool
		want    Level
		changed bool
	}{
		{false, Degraded, true},
		{false, Degraded, false},
		{false, Down, true},
		{true, Down, false},
		{true, OK, true},
	}
	for i, tc := range cases {
		changed := m.Observe(tc.success)
		if m.Level != tc.want || changed != tc.changed {
			t.Fatalf("step %d: got %s changed=%t, want %s changed=%t", i, m.Level, changed, tc.want, tc.changed)
		}
	}
}
