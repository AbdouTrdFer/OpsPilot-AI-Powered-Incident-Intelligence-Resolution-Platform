#!/usr/bin/env node
// Sends a sample alert to the webhook, in the format Alertmanager uses, to try alert ingestion
// without a monitoring system. Needs OPSPILOT_WEBHOOK_TOKEN (or .env) and a registered service.
//
//   node scripts/send-alert.mjs                       # payments-gateway starts failing
//   node scripts/send-alert.mjs                       # again: reported as DUPLICATE, nothing changes
//   node scripts/send-alert.mjs resolved              # the alert stops: added as evidence
//   node scripts/send-alert.mjs firing --service=checkout-api --api=http://localhost:8080
//
// The alert "starts" at the top of the current hour, so repeating the command within the hour repeats
// the same occurrence. Use --started=<ISO time> for another one.
import { request, setting } from "./lib/api.mjs";

const option = (name, fallback) => process.argv.find((arg) => arg.startsWith(`--${name}=`))?.slice(name.length + 3) ?? fallback;
const status = process.argv.includes("resolved") ? "resolved" : "firing";
const service = option("service", "payments-gateway");
const api = option("api", process.env.OPSPILOT_API_URL ?? "http://localhost:8080").replace(/\/+$/, "");
const hour = new Date();
hour.setMinutes(0, 0, 0);
const startsAt = new Date(option("started", hour.toISOString())).toISOString();

const token = setting("OPSPILOT_WEBHOOK_TOKEN");
if (!token) throw new Error("Set OPSPILOT_WEBHOOK_TOKEN, or create .env with: node scripts/setup-env.mjs");

const alert = (name, severity, summary, description) => ({
  status,
  labels: { alertname: name, service, severity, environment: "production" },
  annotations: { summary, description },
  startsAt,
  endsAt: status === "resolved" ? new Date().toISOString() : "0001-01-01T00:00:00Z",
  generatorURL: `http://prometheus.example/graph?g0.expr=${encodeURIComponent(name)}`,
  fingerprint: `sample-${service}-${name}`,
});

const response = await request(api, "POST", "/api/v1/webhooks/alertmanager", {
  token,
  body: {
    version: "4",
    groupKey: `{}/{service="${service}"}:{sample="true"}`,
    status,
    receiver: "opspilot",
    alerts: [
      alert("UpstreamTimeouts", "critical", "Card payments time out at the processor",
        "42% of requests to the card processor returned 504 in the last 5 minutes; the circuit breaker is open."),
      alert("HighLatency", "warning", "p99 latency above 8 s", "Requests wait for the upstream timeout before failing."),
    ],
  },
});
for (const result of response.alerts) {
  console.log(`${result.status} ${result.fingerprint}: ${result.outcome}${result.incidentId ? ` -> incident ${result.incidentId}` : ""}`);
}
