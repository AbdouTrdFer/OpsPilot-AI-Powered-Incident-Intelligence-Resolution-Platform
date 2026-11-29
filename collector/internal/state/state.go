package state

type Level string

const (
	OK       Level = "OK"
	Degraded Level = "DEGRADED"
	Down     Level = "DOWN"
)

// Machine keeps only technical probe state; incident severity and resolution belong to Java.
type Machine struct {
	Level     Level
	failures  int
	successes int
}

func New() Machine {
	return Machine{Level: OK}
}

// Observe returns true only when a state transition should produce a signal.
// One failed probe is degraded; three failures are down; two successes recover.
func (m *Machine) Observe(success bool) bool {
	previous := m.Level
	if success {
		m.successes++
		m.failures = 0
		if m.Level != OK && m.successes >= 2 {
			m.Level = OK
		}
	} else {
		m.failures++
		m.successes = 0
		if m.failures >= 3 {
			m.Level = Down
		} else if m.Level == OK {
			m.Level = Degraded
		}
	}
	return m.Level != previous
}
