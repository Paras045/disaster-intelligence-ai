CREATE TABLE IF NOT EXISTS live_station_mappings (
    station_id TEXT NOT NULL,
    source TEXT NOT NULL,
    provider_station_id TEXT,
    latitude DOUBLE PRECISION,
    longitude DOUBLE PRECISION,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    PRIMARY KEY (station_id, source),
    CHECK (
        (latitude IS NULL AND longitude IS NULL)
        OR (latitude IS NOT NULL AND longitude IS NOT NULL)
    )
);

CREATE TABLE IF NOT EXISTS live_observations (
    station_id TEXT NOT NULL,
    "date" DATE NOT NULL,
    rainfall_mm DOUBLE PRECISION,
    discharge DOUBLE PRECISION,
    source TEXT NOT NULL,
    fetched_at TIMESTAMPTZ NOT NULL,
    data_kind TEXT NOT NULL,
    is_stale BOOLEAN NOT NULL DEFAULT FALSE,
    PRIMARY KEY (station_id, "date", data_kind, source),
    FOREIGN KEY (station_id, source)
        REFERENCES live_station_mappings (station_id, source),
    CHECK (rainfall_mm IS NULL OR rainfall_mm >= 0),
    CHECK (discharge IS NULL OR discharge >= 0),
    CHECK (rainfall_mm IS NULL OR discharge IS NULL)
);

CREATE TABLE IF NOT EXISTS rainfall_forecasts (
    station_id TEXT NOT NULL,
    forecast_date DATE NOT NULL,
    issued_at TIMESTAMPTZ NOT NULL,
    rainfall_mm DOUBLE PRECISION,
    source TEXT NOT NULL,
    data_kind TEXT NOT NULL,
    is_stale BOOLEAN NOT NULL DEFAULT FALSE,
    PRIMARY KEY (station_id, forecast_date, issued_at, source, data_kind),
    FOREIGN KEY (station_id, source)
        REFERENCES live_station_mappings (station_id, source),
    CHECK (rainfall_mm IS NULL OR rainfall_mm >= 0)
);

CREATE INDEX IF NOT EXISTS live_observations_station_date_idx
    ON live_observations (station_id, "date" DESC);
CREATE INDEX IF NOT EXISTS rainfall_forecasts_station_issue_idx
    ON rainfall_forecasts (station_id, issued_at DESC, forecast_date);
