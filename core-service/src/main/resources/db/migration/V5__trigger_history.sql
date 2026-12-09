CREATE TABLE trigger_history (
    id UUID PRIMARY KEY,
    subject_type VARCHAR(32) NOT NULL,
    subject_id VARCHAR(255) NOT NULL,
    hazard VARCHAR(16) NOT NULL,
    trigger_level VARCHAR(24) NOT NULL,
    reason_values JSONB NOT NULL DEFAULT '[]'::jsonb,
    computed_at TIMESTAMPTZ NOT NULL
);

CREATE INDEX trigger_history_subject_hazard_time_idx
    ON trigger_history (subject_type, subject_id, hazard, computed_at DESC);
