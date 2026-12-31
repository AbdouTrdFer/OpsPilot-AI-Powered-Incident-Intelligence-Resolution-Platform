#!/usr/bin/env node
// Seeds a running OpsPilot backend with a small, realistic demo dataset.
//
//   node scripts/seed-demo.mjs [apiBaseUrl]      (default http://localhost:8080; Node 18+, no deps)
//
// Creates three services, four runbooks, five resolved historical incidents and two active
// incidents with evidence and notes, so similar-incident search, runbook recommendations and
// analysis have something to work with. Run it once per database.
// Signs in as the administrator (OPSPILOT_ADMIN_PASSWORD, or .env). With OPSPILOT_DEMO_PASSWORD it
// also creates the accounts "responder" and "viewer".
// Services that already exist (same name) are reused, so re-running adds incidents but no
// duplicate services.

import { connect, setting } from "./lib/api.mjs";

const api = (process.argv[2] ?? process.env.OPSPILOT_API_URL ?? "http://localhost:8080").replace(/\/+$/, "");
const call = await connect(api);

const services = [
  { name: "checkout-api", description: "Cart checkout and payment orchestration" },
  { name: "payments-gateway", description: "Card processor integration" },
  { name: "search-service", description: "Product search backed by Elasticsearch" },
];

const runbooks = [
  {
    service: "checkout-api",
    title: "Database connection pool exhaustion",
    symptoms: "Timeouts acquiring JDBC connections, HikariPool errors, 5xx on write endpoints",
    steps: "1. Check pool active/max metrics\n2. Look for long-running transactions\n3. Roll back recent deploys touching pool config\n4. Temporarily raise pool size if the database has headroom",
    tags: ["database", "connection-pool", "latency"],
  },
  {
    service: "payments-gateway",
    title: "Upstream card processor degradation",
    symptoms: "Elevated latency or 502/504 from the processor, circuit breaker opening",
    steps: "1. Check processor status page\n2. Confirm circuit breaker state\n3. Fail over to the secondary processor\n4. Notify payments on-call",
    tags: ["dependency", "timeout", "third-party"],
  },
  {
    service: "search-service",
    title: "JVM heap pressure and long GC pauses",
    symptoms: "OutOfMemoryError, GC pauses over 1s, pods OOMKilled and restarting",
    steps: "1. Capture a heap histogram\n2. Check recent query or mapping changes\n3. Roll back if correlated with a deploy\n4. Increase heap only after finding the cause",
    tags: ["memory", "jvm", "gc"],
  },
  {
    service: null,
    title: "Expired TLS certificate",
    symptoms: "TLS handshake failures, certificate expired errors from clients",
    steps: "1. Identify the expired certificate and its owner\n2. Rotate via the certificate manager\n3. Add expiry alerting at 30/7/1 days",
    tags: ["tls", "certificate", "security"],
  },
];

const history = [
  ["checkout-api", "HIGH", "Checkout 5xx from database connection pool exhaustion", "Write requests failing with HikariPool connection timeouts after release 2024.18", "Rolled back release 2024.18 which halved maxPoolSize; added pool saturation alert"],
  ["payments-gateway", "CRITICAL", "Card payments timing out at upstream processor", "504s from processor API, circuit breaker open for 12 minutes", "Failed over to the secondary processor; primary recovered after their incident"],
  ["search-service", "HIGH", "Search pods OOMKilled during catalog reindex", "OutOfMemoryError and GC pauses during nightly reindex", "Reduced reindex batch size from 5000 to 500 and capped aggregation buckets"],
  ["checkout-api", "MEDIUM", "Slow checkout caused by long-running database transactions", "p99 latency 4s; long transactions holding connections", "Killed a stuck batch job holding row locks and added a statement timeout"],
  ["payments-gateway", "HIGH", "TLS handshake failures to card processor", "Certificate expired errors on outbound calls", "Rotated the expired client certificate and added expiry alerting"],
];

const active = [
  {
    service: "checkout-api",
    severity: "CRITICAL",
    title: "Checkout errors: connection timeouts after deploy",
    description: "Customers see 503 on checkout since 10:05; error rate 18%",
    evidence: [
      { type: "ALERT", source: "grafana", content: "checkout-api 5xx rate 18% (threshold 2%) since 10:05 UTC" },
      { type: "LOG", source: "loki", content: "HikariPool-1 - Connection is not available, request timed out after 30000ms" },
      { type: "DEPLOYMENT", source: "argo-cd", content: "checkout-api release 2025.03 deployed at 10:02 UTC (changed datasource settings)" },
    ],
    notes: ["Pool usage pinned at 100% since 10:03"],
    investigate: true,
  },
  {
    service: "search-service",
    severity: "HIGH",
    title: "Search latency spike with pod restarts",
    description: "p95 latency 6s, pods restarting every few minutes",
    evidence: [
      { type: "METRIC", source: "prometheus", content: "jvm_gc_pause_seconds p99 = 2.4s; container restarts = 7 in 15m" },
      { type: "LOG", source: "kubectl", content: "Last State: Terminated, Reason: OOMKilled" },
    ],
    notes: [],
    investigate: false,
  },
];

const demoPassword = setting("OPSPILOT_DEMO_PASSWORD");
if (demoPassword) {
  const known = new Set((await call("GET", "/api/v1/users")).map((user) => user.username));
  for (const [username, displayName, role] of [["responder", "Rania Responder", "RESPONDER"], ["viewer", "Victor Viewer", "VIEWER"]]) {
    if (!known.has(username)) await call("POST", "/api/v1/users", { username, displayName, role, password: demoPassword });
  }
  console.log("users: responder, viewer (password: OPSPILOT_DEMO_PASSWORD)");
}

const existing = await call("GET", "/api/v1/services");
const ids = new Map(existing.map((service) => [service.name, service.id]));
for (const service of services) {
  if (!ids.has(service.name)) {
    ids.set(service.name, (await call("POST", "/api/v1/services", service)).id);
  }
}
console.log(`services: ${services.map((service) => service.name).join(", ")}`);

for (const runbook of runbooks) {
  const { service, ...body } = runbook;
  await call("POST", "/api/v1/runbooks", { ...body, serviceId: service ? ids.get(service) : null });
}
console.log(`runbooks: ${runbooks.length}`);

for (const [service, severity, title, description, resolution] of history) {
  const incident = await call("POST", "/api/v1/incidents", { serviceId: ids.get(service), severity, title, description });
  await call("PATCH", `/api/v1/incidents/${incident.id}/status`, { status: "INVESTIGATING" });
  await call("PATCH", `/api/v1/incidents/${incident.id}/status`, { status: "RESOLVED", resolutionSummary: resolution });
}
console.log(`resolved history: ${history.length}`);

for (const item of active) {
  const incident = await call("POST", "/api/v1/incidents", {
    serviceId: ids.get(item.service),
    severity: item.severity,
    title: item.title,
    description: item.description,
  });
  if (item.investigate) {
    await call("PATCH", `/api/v1/incidents/${incident.id}/status`, { status: "INVESTIGATING" });
  }
  for (const evidence of item.evidence) {
    await call("POST", `/api/v1/incidents/${incident.id}/evidence`, evidence);
  }
  for (const note of item.notes) {
    await call("POST", `/api/v1/incidents/${incident.id}/notes`, { note });
  }
  console.log(`active incident: ${item.title} -> ${incident.id}`);
}
console.log("Done. Open http://localhost:3000/incidents and run an analysis on an active incident.");
