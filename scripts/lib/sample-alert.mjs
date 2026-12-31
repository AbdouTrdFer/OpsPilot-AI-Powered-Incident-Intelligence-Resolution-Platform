// The sample notification sent by send-alert.mjs and by the recorded demo: two alerts about one
// problem, in the format of an Alertmanager webhook (payload version 4).
export function sampleNotification({ service = "payments-gateway", status = "firing", startsAt }) {
  const alert = (alertname, severity, summary, description) => ({
    status,
    labels: { alertname, service, severity, environment: "production" },
    annotations: { summary, description },
    startsAt,
    endsAt: status === "resolved" ? new Date().toISOString() : "0001-01-01T00:00:00Z",
    generatorURL: `http://prometheus.example/graph?g0.expr=${encodeURIComponent(alertname)}`,
    fingerprint: `sample-${service}-${alertname}`,
  });
  return {
    version: "4",
    groupKey: `{}/{service="${service}"}:{sample="true"}`,
    status,
    receiver: "opspilot",
    alerts: [
      alert("UpstreamTimeouts", "critical", "Card payments time out at the processor",
        "42% of requests to the card processor returned 504 in the last 5 minutes; the circuit breaker is open."),
      alert("HighLatency", "warning", "p99 latency above 8 s", "Requests wait for the upstream timeout before failing."),
    ],
  };
}
