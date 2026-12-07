ALTER TABLE sos_incidents
    ALTER COLUMN reporter_id DROP NOT NULL,
    ALTER COLUMN description DROP NOT NULL,
    ADD COLUMN category VARCHAR(32),
    ADD COLUMN affected_count BIGINT,
    ADD COLUMN urgency VARCHAR(16),
    ADD COLUMN assigned_team_id UUID REFERENCES users(id);

ALTER TABLE sos_incidents
    ALTER COLUMN status SET DEFAULT 'SOS_RECEIVED',
    ADD CONSTRAINT sos_incidents_category_check
        CHECK (category IS NULL OR category IN (
            'MEDICAL', 'TRAPPED_FLOOD', 'FOOD_WATER', 'POWER_DOWN'
        )),
    ADD CONSTRAINT sos_incidents_affected_count_check
        CHECK (affected_count IS NULL OR affected_count > 0),
    ADD CONSTRAINT sos_incidents_urgency_check
        CHECK (urgency IS NULL OR urgency IN ('LOW', 'HIGH', 'CRITICAL'));

ALTER TABLE sos_reports
    ALTER COLUMN reporter_id DROP NOT NULL,
    ALTER COLUMN report DROP NOT NULL,
    ADD COLUMN phone_number VARCHAR(32),
    ADD COLUMN is_unverified BOOLEAN;

ALTER TABLE incident_status_history
    ADD COLUMN changed_by_role VARCHAR(32);

CREATE TABLE incident_urgency_history (
    id UUID PRIMARY KEY,
    incident_id UUID NOT NULL REFERENCES sos_incidents(id),
    previous_urgency VARCHAR(16) NOT NULL
        CHECK (previous_urgency IN ('LOW', 'HIGH', 'CRITICAL')),
    new_urgency VARCHAR(16) NOT NULL
        CHECK (new_urgency IN ('LOW', 'HIGH', 'CRITICAL')),
    reason TEXT NOT NULL,
    changed_by UUID REFERENCES users(id),
    changed_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX sos_incidents_category_status_idx
    ON sos_incidents (category, status);
CREATE INDEX sos_incidents_assigned_team_id_idx
    ON sos_incidents (assigned_team_id);
CREATE INDEX sos_reports_incident_created_at_idx
    ON sos_reports (incident_id, created_at);
CREATE INDEX incident_urgency_history_incident_id_idx
    ON incident_urgency_history (incident_id);
