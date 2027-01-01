# ADR 0006: Idempotent alert webhook

- Status: Accepted
- Date: 2026-12-31

## Context

Most incidents start as an alert. Copying alerts into OpsPilot by hand is slow and loses detail, and the
analysis can only cite evidence that was attached. Monitoring systems deliver notifications *at least
once*: they repeat them on a timer, retry after errors, and highly available Alertmanager pairs may both
send the same one at the same moment. Naive handling would flood responders with duplicates.

## Decision

`POST /api/v1/webhooks/alertmanager` accepts the Alertmanager webhook payload (version 4), which Grafana's
webhook contact point also sends.

**Authentication.** The sender presents one shared token, `OPSPILOT_WEBHOOK_TOKEN` (at least 32 characters),
as a bearer token. The endpoint has its own security filter chain: this token works nowhere else, and user
sessions do not work here. Without a configured token the webhook accepts nobody.

**Which incident.** Alerts with the same Alertmanager group *and* service share one incident while it is
active. Once people have resolved it, a new occurrence opens a new incident. The `service` label selects a
registered service by name.

**Without duplicates.** An alert's state is identified by group, fingerprint, start time and status, and is
stored in the same transaction as the evidence it produced. Before anything is decided, the transaction
locks the group's row (`SELECT … FOR UPDATE`), so simultaneous deliveries are processed one after the other
on whichever replicas they arrive. A failed delivery leaves nothing behind and can simply be repeated.

**Resolved alerts** become evidence. They never resolve the incident: a quiet alert does not say what was
fixed, and OpsPilot requires that summary because later analyses learn from it.

**Answers.** A valid notification always gets `200` with an outcome per alert. An alert for an unknown
service would fail again on every retry, so it is reported in the answer, logged, and counted in the
`opspilot.alerts.received` meter. Only outages answer `5xx`, which makes the sender retry.

## Alternatives

| Alternative | Why not |
| --- | --- |
| Deduplicate by title and time window | Guesses: merges different problems and splits long ones |
| Unique constraint only, without the lock | Prevents duplicate evidence, but two *different* alerts of a new group arriving together would open two incidents |
| Message queue in front | Adds a system to run. The sender already retries, and the work per alert is a few inserts |
| Register unknown services automatically | A typo in a label would silently create a service; registering is an administrator's decision |
| HMAC signatures | Safer against a leaked request, but Alertmanager cannot create them |

## Consequences

- An alert that keeps firing after people resolved the incident does not reopen it.
- A group that covers several services produces one incident per service.
- An incident keeps the severity it was opened with; responders judge escalation.

## Known limitations

- One token for all senders. Rotating it means changing sender and backend together.
- Receipts are kept forever. They are small, but a retention job will be needed at high volume.
- Alert text is untrusted input. It is stored as plain text, escaped by the dashboard, and passed to the
  model as quoted evidence, never as instructions (ADR 0002).
