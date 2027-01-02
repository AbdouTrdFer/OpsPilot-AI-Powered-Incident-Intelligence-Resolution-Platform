-- People who can sign in, their sessions, and who performed each timeline entry.

-- username is stored in lower case, so the unique constraint is case-insensitive in effect.
CREATE TABLE app_users (
    id            VARCHAR2(36 CHAR)           NOT NULL,
    username      VARCHAR2(50 CHAR)           NOT NULL,
    display_name  VARCHAR2(100 CHAR)          NOT NULL,
    password_hash VARCHAR2(200 CHAR)          NOT NULL,
    role          VARCHAR2(16 CHAR)           NOT NULL,
    enabled       NUMBER(1)                   NOT NULL,
    created_at    TIMESTAMP(9) WITH TIME ZONE NOT NULL,
    version       NUMBER(19)                  NOT NULL,
    CONSTRAINT pk_app_users PRIMARY KEY (id),
    CONSTRAINT uq_app_users_username UNIQUE (username),
    CONSTRAINT ck_app_users_role CHECK (role IN ('ADMIN', 'RESPONDER', 'VIEWER')),
    CONSTRAINT ck_app_users_enabled CHECK (enabled IN (0, 1))
);

-- Only the SHA-256 of a session token is stored: a leaked table cannot be used to sign in.
CREATE TABLE user_sessions (
    token_hash VARCHAR2(64 CHAR)           NOT NULL,
    user_id    VARCHAR2(36 CHAR)           NOT NULL,
    created_at TIMESTAMP(9) WITH TIME ZONE NOT NULL,
    expires_at TIMESTAMP(9) WITH TIME ZONE NOT NULL,
    CONSTRAINT pk_user_sessions PRIMARY KEY (token_hash),
    CONSTRAINT fk_user_sessions_user FOREIGN KEY (user_id) REFERENCES app_users (id)
);
CREATE INDEX ix_user_sessions_user ON user_sessions (user_id);

-- The username is copied, not referenced: history must not change when an account does.
-- Entries written before this migration have no actor.
ALTER TABLE incident_events ADD actor VARCHAR2(50 CHAR);
