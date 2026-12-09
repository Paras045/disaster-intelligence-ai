ALTER TABLE check_ins
    ALTER COLUMN user_id DROP NOT NULL,
    ADD COLUMN phone_reference_hash CHAR(64),
    ADD COLUMN status VARCHAR(16) NOT NULL DEFAULT 'SAFE',
    ADD CONSTRAINT check_ins_status_valid
        CHECK (status IN ('SAFE'));

CREATE UNIQUE INDEX check_ins_phone_reference_hash_uidx
    ON check_ins (phone_reference_hash)
    WHERE phone_reference_hash IS NOT NULL;

CREATE TABLE public_checkin_lookup_attempts (
    id UUID PRIMARY KEY,
    phone_hash CHAR(64) NOT NULL,
    ip_hash CHAR(64) NOT NULL,
    succeeded BOOLEAN NOT NULL,
    attempted_at TIMESTAMPTZ NOT NULL
);

CREATE INDEX public_checkin_lookup_attempts_time_idx
    ON public_checkin_lookup_attempts (attempted_at DESC);
