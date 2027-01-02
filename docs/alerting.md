# Connecting your monitoring

OpsPilot opens incidents from alerts sent by Prometheus Alertmanager or Grafana. The design is explained in
[ADR 0006](adr/0006-alert-ingestion.md).

## Before you start

1. Set `OPSPILOT_WEBHOOK_TOKEN` to a random value of at least 32 characters
   (`node scripts/setup-env.mjs` does that for local use) and restart the backend.
2. Register each service in OpsPilot, and give your alerts a `service` label with the same name. Upper and
   lower case do not matter.

## Alertmanager

```yaml
route:
  receiver: opspilot
  group_by: [service, alertname]   # one incident per service and alert name
  repeat_interval: 4h              # repeats are recognised as duplicates

receivers:
  - name: opspilot
    webhook_configs:
      - url: https://opspilot.example/api/v1/webhooks/alertmanager
        send_resolved: true
        max_alerts: 100
        http_config:
          authorization:
            type: Bearer
            credentials_file: /etc/alertmanager/opspilot-token
```

## Grafana

Create a contact point of type *Webhook* with the same URL. Under the optional settings, choose the
authorization header scheme `Bearer` and enter the token as credentials.

## How alerts are mapped

| Alert | Incident |
| --- | --- |
| `labels.service` | service (required) |
| `labels.alertname`, `annotations.summary` | title |
| `annotations.description` | description |
| `labels.severity`: `critical`, `page`, `p1` | `CRITICAL` |
| … `high`, `error`, `major`, `p2` | `HIGH` |
| … `low`, `info`, `none`, `p4` | `LOW` |
| … anything else, or no label | `MEDIUM` |
| all labels, annotations and the rule link | evidence of type `ALERT` |

The answer lists what happened to each alert:

| Outcome | Meaning |
| --- | --- |
| `INCIDENT_CREATED` | The alert opened a new incident |
| `EVIDENCE_ADDED` | The alert, or its resolution, was added to the group's incident |
| `DUPLICATE` | Already processed; nothing changed |
| `UNKNOWN_SERVICE` | No `service` label, or no registered service with that name. Also logged as a warning |
| `IGNORED` | A resolution for an alert OpsPilot never saw firing |

## Try it without a monitoring system

```bash
node scripts/seed-demo.mjs             # once: registers the sample services
node scripts/send-alert.mjs            # opens an incident for payments-gateway
node scripts/send-alert.mjs            # DUPLICATE
node scripts/send-alert.mjs resolved   # EVIDENCE_ADDED; the incident stays open
```
