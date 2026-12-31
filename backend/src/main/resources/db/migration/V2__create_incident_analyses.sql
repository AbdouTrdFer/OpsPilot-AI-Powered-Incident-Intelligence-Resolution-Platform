-- Audit record of every AI or rule-based analysis run.
--
-- Hypotheses, steps and cited sources are an immutable snapshot of what the responder saw. They are
-- always read back whole and never queried by field, so they are stored as JSON documents.
CREATE TABLE incident_analyses (
    id                    VARCHAR2(36 CHAR)           NOT NULL,
    incident_id           VARCHAR2(36 CHAR)           NOT NULL,
    provider              VARCHAR2(50 CHAR)           NOT NULL,
    model                 VARCHAR2(100 CHAR),
    prompt_version        VARCHAR2(100 CHAR)          NOT NULL,
    outcome               VARCHAR2(16 CHAR)           NOT NULL,
    latency_millis        NUMBER(19)                  NOT NULL,
    input_tokens          NUMBER(19)                  NOT NULL,
    output_tokens         NUMBER(19)                  NOT NULL,
    created_at            TIMESTAMP(9) WITH TIME ZONE NOT NULL,
    feedback_verdict      VARCHAR2(32 CHAR),
    feedback_submitted_at TIMESTAMP(9) WITH TIME ZONE,
    feedback_comment      CLOB,
    fallback_reason       CLOB,
    summary               CLOB                        NOT NULL,
    hypotheses_json       CLOB                        NOT NULL,
    next_steps_json       CLOB                        NOT NULL,
    sources_json          CLOB                        NOT NULL,
    adjustments_json      CLOB                        NOT NULL,
    CONSTRAINT pk_incident_analyses PRIMARY KEY (id),
    CONSTRAINT fk_incident_analyses_incident FOREIGN KEY (incident_id) REFERENCES incidents (id),
    CONSTRAINT ck_incident_analyses_outcome CHECK (outcome IN ('GENERATED', 'FALLBACK'))
);
CREATE INDEX ix_incident_analyses_incident ON incident_analyses (incident_id, created_at);
