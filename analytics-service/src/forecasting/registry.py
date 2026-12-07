import json
from pathlib import Path

import psycopg

SCHEMA_FILE = Path(__file__).with_name("schema.sql")


def register_model(database_url: str, metadata: dict) -> None:
    schema = SCHEMA_FILE.read_text(encoding="utf-8")
    with psycopg.connect(database_url) as connection:
        for statement in schema.split(";"):
            if statement.strip():
                connection.execute(statement)
        connection.execute(
            """
                INSERT INTO model_registry
                    (model_name, version, training_date, trained_at,
                     artifact_path, metrics)
                VALUES (%s, %s, %s, %s, %s, %s::jsonb)
                ON CONFLICT (model_name, version)
                DO UPDATE SET
                    training_date = EXCLUDED.training_date,
                    trained_at = EXCLUDED.trained_at,
                    artifact_path = EXCLUDED.artifact_path,
                    metrics = EXCLUDED.metrics
            """,
            (
                metadata["model_name"],
                metadata["version"],
                metadata["training_date"],
                metadata["trained_at"],
                metadata["artifact_path"],
                json.dumps(metadata["metrics"]),
            ),
        )
