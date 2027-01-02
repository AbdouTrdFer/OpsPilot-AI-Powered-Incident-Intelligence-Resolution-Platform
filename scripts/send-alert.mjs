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
import { sampleNotification } from "./lib/sample-alert.mjs";

const option = (name, fallback) => process.argv.find((arg) => arg.startsWith(`--${name}=`))?.slice(name.length + 3) ?? fallback;
const status = process.argv.includes("resolved") ? "resolved" : "firing";
const service = option("service", "payments-gateway");
const api = option("api", process.env.OPSPILOT_API_URL ?? "http://localhost:8080").replace(/\/+$/, "");
const hour = new Date();
hour.setMinutes(0, 0, 0);
const startsAt = new Date(option("started", hour.toISOString())).toISOString();

const token = setting("OPSPILOT_WEBHOOK_TOKEN");
if (!token) throw new Error("Set OPSPILOT_WEBHOOK_TOKEN, or create .env with: node scripts/setup-env.mjs");

const response = await request(api, "POST", "/api/v1/webhooks/alertmanager", {
  token,
  body: sampleNotification({ service, status, startsAt }),
});
for (const result of response.alerts) {
  console.log(`${result.status} ${result.fingerprint}: ${result.outcome}${result.incidentId ? ` -> incident ${result.incidentId}` : ""}`);
}
