-- Services, incidents, their audit timeline and evidence, and runbooks.
--
-- Conventions: UUIDs are stored as readable text; TIMESTAMP(9) WITH TIME ZONE keeps the full
-- precision of java.time.Instant (always written in UTC); free text that can exceed VARCHAR2's
-- 4000 *bytes* once accents or emoji are involved is a CLOB. Applied migrations are immutable:
-- change the schema by adding a new version.

CREATE TABLE monitored_services (
    id          VARCHAR2(36 CHAR)           NOT NULL,
    name        VARCHAR2(100 CHAR)          NOT NULL,
    description VARCHAR2(500 CHAR),
    created_at  TIMESTAMP(9) WITH TIME ZONE NOT NULL,
    CONSTRAINT pk_monitored_services PRIMARY KEY (id)
);

-- "version" is the optimistic lock: every update must name the version it read.
CREATE TABLE incidents (
    id                 VARCHAR2(36 CHAR)           NOT NULL,
    service_id         VARCHAR2(36 CHAR)           NOT NULL,
    title              VARCHAR2(150 CHAR)          NOT NULL,
    description        VARCHAR2(1000 CHAR),
    severity           VARCHAR2(16 CHAR)           NOT NULL,
    status             VARCHAR2(16 CHAR)           NOT NULL,
    resolution_summary CLOB,
    created_at         TIMESTAMP(9) WITH TIME ZONE NOT NULL,
    updated_at         TIMESTAMP(9) WITH TIME ZONE NOT NULL,
    resolved_at        TIMESTAMP(9) WITH TIME ZONE,
    version            NUMBER(19)                  NOT NULL,
    CONSTRAINT pk_incidents PRIMARY KEY (id),
    CONSTRAINT fk_incidents_service FOREIGN KEY (service_id) REFERENCES monitored_services (id),
    CONSTRAINT ck_incidents_severity CHECK (severity IN ('LOW', 'MEDIUM', 'HIGH', 'CRITICAL')),
    CONSTRAINT ck_incidents_status CHECK (status IN ('OPEN', 'INVESTIGATING', 'RESOLVED')),
    CONSTRAINT ck_incidents_resolved_at CHECK (
        (status = 'RESOLVED' AND resolved_at IS NOT NULL)
        OR (status <> 'RESOLVED' AND resolved_at IS NULL)
    )
);
CREATE INDEX ix_incidents_created ON incidents (created_at);
CREATE INDEX ix_incidents_service ON incidents (service_id, created_at);
CREATE INDEX ix_incidents_status ON incidents (status, created_at);

-- Append-only audit timeline. entry_no keeps insertion order when two entries share a timestamp.
CREATE TABLE incident_events (
    id              VARCHAR2(36 CHAR)           NOT NULL,
    entry_no        NUMBER(19) GENERATED ALWAYS AS IDENTITY,
    incident_id     VARCHAR2(36 CHAR)           NOT NULL,
    event_type      VARCHAR2(32 CHAR)           NOT NULL,
    previous_status VARCHAR2(16 CHAR),
    current_status  VARCHAR2(16 CHAR)           NOT NULL,
    occurred_at     TIMESTAMP(9) WITH TIME ZONE NOT NULL,
    summary         CLOB                        NOT NULL,
    CONSTRAINT pk_incident_events PRIMARY KEY (id),
    CONSTRAINT fk_incident_events_incident FOREIGN KEY (incident_id) REFERENCES incidents (id)
);
CREATE INDEX ix_incident_events_incident ON incident_events (incident_id, occurred_at);

CREATE TABLE incident_evidence (
    id            VARCHAR2(36 CHAR)           NOT NULL,
    incident_id   VARCHAR2(36 CHAR)           NOT NULL,
    evidence_type VARCHAR2(32 CHAR)           NOT NULL,
    source        VARCHAR2(100 CHAR),
    observed_at   TIMESTAMP(9) WITH TIME ZONE NOT NULL,
    recorded_at   TIMESTAMP(9) WITH TIME ZONE NOT NULL,
    content       CLOB                        NOT NULL,
    CONSTRAINT pk_incident_evidence PRIMARY KEY (id),
    CONSTRAINT fk_incident_evidence_incident FOREIGN KEY (incident_id) REFERENCES incidents (id)
);
CREATE INDEX ix_incident_evidence_incident ON incident_evidence (incident_id, observed_at);

-- service_id is null for runbooks that apply to every service.
CREATE TABLE runbooks (
    id         VARCHAR2(36 CHAR)           NOT NULL,
    service_id VARCHAR2(36 CHAR),
    title      VARCHAR2(150 CHAR)          NOT NULL,
    created_at TIMESTAMP(9) WITH TIME ZONE NOT NULL,
    updated_at TIMESTAMP(9) WITH TIME ZONE NOT NULL,
    version    NUMBER(19)                  NOT NULL,
    symptoms   CLOB,
    steps      CLOB                        NOT NULL,
    CONSTRAINT pk_runbooks PRIMARY KEY (id),
    CONSTRAINT fk_runbooks_service FOREIGN KEY (service_id) REFERENCES monitored_services (id)
);
CREATE INDEX ix_runbooks_service ON runbooks (service_id);

CREATE TABLE runbook_tags (
    runbook_id VARCHAR2(36 CHAR) NOT NULL,
    tag_order  NUMBER(3)         NOT NULL,
    tag        VARCHAR2(40 CHAR) NOT NULL,
    CONSTRAINT pk_runbook_tags PRIMARY KEY (runbook_id, tag),
    CONSTRAINT fk_runbook_tags_runbook FOREIGN KEY (runbook_id) REFERENCES runbooks (id)
);
