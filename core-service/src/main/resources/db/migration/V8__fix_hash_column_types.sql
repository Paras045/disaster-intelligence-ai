-- Fix CHAR(64) to VARCHAR(64) for hash columns to match entity definitions
-- Hash values are fixed-length 64-character hex strings, stored as text

-- check_ins.phone_reference_hash (from V6)
ALTER TABLE check_ins
    ALTER COLUMN phone_reference_hash TYPE VARCHAR(64);

-- check_ins.name_phone_hash (from V7)
ALTER TABLE check_ins
    ALTER COLUMN name_phone_hash TYPE VARCHAR(64);

-- public_checkin_lookup_attempts.phone_hash (from V6)
ALTER TABLE public_checkin_lookup_attempts
    ALTER COLUMN phone_hash TYPE VARCHAR(64);

-- public_checkin_lookup_attempts.ip_hash (from V6)
ALTER TABLE public_checkin_lookup_attempts
    ALTER COLUMN ip_hash TYPE VARCHAR(64);
