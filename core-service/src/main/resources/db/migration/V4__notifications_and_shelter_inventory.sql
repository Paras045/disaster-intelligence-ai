ALTER TABLE shelters
    ADD COLUMN food_packets_current INTEGER,
    ADD COLUMN food_packets_capacity INTEGER,
    ADD COLUMN medical_kits_current INTEGER,
    ADD COLUMN medical_kits_capacity INTEGER,
    ADD CONSTRAINT shelters_food_packets_current_nonnegative
        CHECK (food_packets_current IS NULL OR food_packets_current >= 0),
    ADD CONSTRAINT shelters_food_packets_capacity_nonnegative
        CHECK (food_packets_capacity IS NULL OR food_packets_capacity >= 0),
    ADD CONSTRAINT shelters_food_packets_within_capacity
        CHECK (
            food_packets_current IS NULL
            OR food_packets_capacity IS NULL
            OR food_packets_current <= food_packets_capacity
        ),
    ADD CONSTRAINT shelters_medical_kits_current_nonnegative
        CHECK (medical_kits_current IS NULL OR medical_kits_current >= 0),
    ADD CONSTRAINT shelters_medical_kits_capacity_nonnegative
        CHECK (medical_kits_capacity IS NULL OR medical_kits_capacity >= 0),
    ADD CONSTRAINT shelters_medical_kits_within_capacity
        CHECK (
            medical_kits_current IS NULL
            OR medical_kits_capacity IS NULL
            OR medical_kits_current <= medical_kits_capacity
        );

ALTER TABLE alerts
    ALTER COLUMN issued_by DROP NOT NULL,
    ADD COLUMN alert_type VARCHAR(64),
    ADD COLUMN dedupe_key VARCHAR(255);

CREATE UNIQUE INDEX alerts_active_dedupe_key_uidx
    ON alerts (dedupe_key)
    WHERE status = 'ACTIVE' AND dedupe_key IS NOT NULL;

CREATE INDEX alerts_type_status_idx ON alerts (alert_type, status);
