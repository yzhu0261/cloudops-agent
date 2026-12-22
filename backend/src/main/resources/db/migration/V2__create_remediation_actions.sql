-- Proposed remediation actions. In DRY_RUN mode they are recorded but never executed.

CREATE TABLE remediation_actions (
                                     id                UUID         PRIMARY KEY,
                                     anomaly_event_id  UUID         NOT NULL REFERENCES anomaly_events (id),
                                     function_name     VARCHAR(128) NOT NULL,
                                     action_type       VARCHAR(32)  NOT NULL,
                                     alias_name        VARCHAR(64)  NOT NULL,
                                     from_version      VARCHAR(16)  NOT NULL,
                                     to_version        VARCHAR(16)  NOT NULL,
                                     status            VARCHAR(20)  NOT NULL,
                                     reason            TEXT         NOT NULL,
                                     created_at        TIMESTAMPTZ  NOT NULL,
                                     CONSTRAINT uq_remediation_per_event UNIQUE (anomaly_event_id)
);

CREATE INDEX idx_remediation_function_created
    ON remediation_actions (function_name, created_at);