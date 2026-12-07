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
