CREATE TABLE IF NOT EXISTS model_registry (
    model_name TEXT NOT NULL,
    version TEXT NOT NULL,
    training_date DATE NOT NULL,
    trained_at TIMESTAMPTZ NOT NULL,
    artifact_path TEXT NOT NULL,
    metrics JSONB NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    PRIMARY KEY (model_name, version)
);

CREATE TABLE IF NOT EXISTS station_discharge_thresholds (
    station_id TEXT NOT NULL,
    source TEXT NOT NULL,
    p90_discharge DOUBLE PRECISION NOT NULL,
    p95_discharge DOUBLE PRECISION NOT NULL,
    p99_discharge DOUBLE PRECISION,
    history_count INTEGER NOT NULL CHECK (history_count > 0),
    history_start DATE NOT NULL,
    history_end DATE NOT NULL,
    computed_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    PRIMARY KEY (station_id, source),
    CHECK (p90_discharge >= 0),
    CHECK (p95_discharge >= p90_discharge),
    CHECK (p99_discharge IS NULL OR p99_discharge >= p95_discharge),
    CHECK (history_end >= history_start)
);

ALTER TABLE station_discharge_thresholds
    ADD COLUMN IF NOT EXISTS p99_discharge DOUBLE PRECISION;
