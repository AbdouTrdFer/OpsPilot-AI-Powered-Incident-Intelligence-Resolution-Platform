-- UUIDs remain readable; nanosecond timestamps preserve the Java Instant contract.
CREATE TABLE monitored_services (
    id VARCHAR2(36 CHAR) PRIMARY KEY,
    name VARCHAR2(100 CHAR) NOT NULL,
    description CLOB,
    created_at TIMESTAMP(9) WITH TIME ZONE NOT NULL
);

CREATE TABLE incidents (
    id VARCHAR2(36 CHAR) PRIMARY KEY,
    service_id VARCHAR2(36 CHAR) NOT NULL,
    title VARCHAR2(150 CHAR) NOT NULL,
    description CLOB,
    severity VARCHAR2(16 CHAR) NOT NULL,
    status VARCHAR2(16 CHAR) NOT NULL,
    created_at TIMESTAMP(9) WITH TIME ZONE NOT NULL,
    CONSTRAINT fk_incident_service FOREIGN KEY (service_id) REFERENCES monitored_services(id),
    CONSTRAINT ck_incident_severity CHECK (severity IN ('LOW', 'MEDIUM', 'HIGH', 'CRITICAL')),
    CONSTRAINT ck_incident_status CHECK (status IN ('OPEN', 'INVESTIGATING', 'RESOLVED'))
);
CREATE INDEX ix_incidents_service ON incidents(service_id);
