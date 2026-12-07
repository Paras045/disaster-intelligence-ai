CREATE EXTENSION IF NOT EXISTS postgis;

CREATE TABLE users (
    id UUID PRIMARY KEY,
    email VARCHAR(254) NOT NULL UNIQUE,
    password_hash VARCHAR(60) NOT NULL,
    user_role VARCHAR(32) NOT NULL DEFAULT 'CITIZEN'
        CHECK (user_role IN ('CITIZEN', 'RESCUE_TEAM', 'SHELTER_MANAGER', 'COMMAND_ADMIN')),
    is_active BOOLEAN NOT NULL DEFAULT TRUE,
    refresh_token_hash VARCHAR(64),
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE shelters (
    id UUID PRIMARY KEY,
    name VARCHAR(200) NOT NULL,
    address TEXT NOT NULL,
    location GEOGRAPHY(Point, 4326) NOT NULL,
    capacity INTEGER NOT NULL CHECK (capacity >= 0),
    available_beds INTEGER NOT NULL CHECK (available_beds >= 0),
    manager_id UUID REFERENCES users(id),
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE sos_incidents (
    id UUID PRIMARY KEY,
    reporter_id UUID NOT NULL REFERENCES users(id),
    incident_type VARCHAR(80) NOT NULL,
    description TEXT NOT NULL,
    status VARCHAR(32) NOT NULL DEFAULT 'OPEN',
    location GEOGRAPHY(Point, 4326) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE sos_reports (
    id UUID PRIMARY KEY,
    incident_id UUID NOT NULL REFERENCES sos_incidents(id),
    reporter_id UUID NOT NULL REFERENCES users(id),
    report TEXT NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE incident_status_history (
    id UUID PRIMARY KEY,
    incident_id UUID NOT NULL REFERENCES sos_incidents(id),
    previous_status VARCHAR(32),
    new_status VARCHAR(32) NOT NULL,
    changed_by UUID NOT NULL REFERENCES users(id),
    note TEXT,
    changed_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE relief_dispatches (
    id UUID PRIMARY KEY,
    incident_id UUID NOT NULL REFERENCES sos_incidents(id),
    rescue_team_id UUID NOT NULL REFERENCES users(id),
    status VARCHAR(32) NOT NULL DEFAULT 'ASSIGNED',
    destination_location GEOGRAPHY(Point, 4326) NOT NULL,
    dispatched_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE check_ins (
    id UUID PRIMARY KEY,
    user_id UUID NOT NULL REFERENCES users(id),
    shelter_id UUID REFERENCES shelters(id),
    location GEOGRAPHY(Point, 4326) NOT NULL,
    checked_in_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    checked_out_at TIMESTAMPTZ
);

CREATE TABLE river_stations (
    id UUID PRIMARY KEY,
    name VARCHAR(200) NOT NULL UNIQUE,
    river_name VARCHAR(200) NOT NULL,
    location GEOGRAPHY(Point, 4326) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE alerts (
    id UUID PRIMARY KEY,
    title VARCHAR(200) NOT NULL,
    description TEXT NOT NULL,
    severity VARCHAR(32) NOT NULL,
    status VARCHAR(32) NOT NULL DEFAULT 'ACTIVE',
    location GEOGRAPHY(Point, 4326) NOT NULL,
    issued_by UUID NOT NULL REFERENCES users(id),
    issued_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    expires_at TIMESTAMPTZ
);

CREATE INDEX shelters_location_gix ON shelters USING GIST (location);
CREATE INDEX sos_incidents_location_gix ON sos_incidents USING GIST (location);
CREATE INDEX relief_dispatches_destination_location_gix
    ON relief_dispatches USING GIST (destination_location);
CREATE INDEX check_ins_location_gix ON check_ins USING GIST (location);
CREATE INDEX river_stations_location_gix ON river_stations USING GIST (location);
CREATE INDEX alerts_location_gix ON alerts USING GIST (location);

CREATE INDEX sos_incidents_reporter_id_idx ON sos_incidents (reporter_id);
CREATE INDEX sos_reports_incident_id_idx ON sos_reports (incident_id);
CREATE INDEX incident_status_history_incident_id_idx ON incident_status_history (incident_id);
CREATE INDEX relief_dispatches_incident_id_idx ON relief_dispatches (incident_id);
CREATE INDEX check_ins_user_id_idx ON check_ins (user_id);
