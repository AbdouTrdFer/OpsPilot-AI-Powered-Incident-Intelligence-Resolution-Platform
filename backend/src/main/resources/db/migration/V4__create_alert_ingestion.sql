-- Which incident an alert group belongs to, and which alerts were already processed.

-- One row per (Alertmanager group, service). Deliveries lock this row, so simultaneous deliveries for
-- the same group are processed one after the other, whichever replica receives them. incident_id is the
-- most recent incident opened for the group.
CREATE TABLE alert_groups (
    correlation_key VARCHAR2(64 CHAR)           NOT NULL,
    service_id      VARCHAR2(36 CHAR)           NOT NULL,
    incident_id     VARCHAR2(36 CHAR),
    created_at      TIMESTAMP(9) WITH TIME ZONE NOT NULL,
    CONSTRAINT pk_alert_groups PRIMARY KEY (correlation_key),
    CONSTRAINT fk_alert_groups_service FOREIGN KEY (service_id) REFERENCES monitored_services (id),
    CONSTRAINT fk_alert_groups_incident FOREIGN KEY (incident_id) REFERENCES incidents (id)
);

-- One row per processed state of an alert occurrence. The key hashes group, fingerprint, start time and
-- status, so a repeated delivery hits the primary key.
CREATE TABLE alert_receipts (
    receipt_key     VARCHAR2(64 CHAR)           NOT NULL,
    correlation_key VARCHAR2(64 CHAR)           NOT NULL,
    incident_id     VARCHAR2(36 CHAR)           NOT NULL,
    received_at     TIMESTAMP(9) WITH TIME ZONE NOT NULL,
    CONSTRAINT pk_alert_receipts PRIMARY KEY (receipt_key),
    CONSTRAINT fk_alert_receipts_group FOREIGN KEY (correlation_key) REFERENCES alert_groups (correlation_key),
    CONSTRAINT fk_alert_receipts_incident FOREIGN KEY (incident_id) REFERENCES incidents (id)
);
CREATE INDEX ix_alert_receipts_group ON alert_receipts (correlation_key);
CREATE INDEX ix_alert_receipts_incident ON alert_receipts (incident_id);
