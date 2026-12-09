ALTER TABLE check_ins
    ADD COLUMN name_phone_hash CHAR(64);

CREATE INDEX check_ins_name_phone_hash_time_idx
    ON check_ins (name_phone_hash, checked_in_at DESC)
    WHERE name_phone_hash IS NOT NULL;
