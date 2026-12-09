from datetime import date
from pathlib import Path
from typing import Sequence

import psycopg

from .errors import PredictionStoreUnavailable

SCHEMA_FILE = Path(__file__).with_name("schema.sql")


class PostgresPredictionStore:
    def __init__(self, database_url: str, connect_timeout: int = 5):
        self._database_url = database_url
        self._connect_timeout = connect_timeout

    def ensure_schema(self) -> None:
        schema = SCHEMA_FILE.read_text(encoding="utf-8")
        try:
            with self._connect() as connection:
                for statement in schema.split(";"):
                    if statement.strip():
                        connection.execute(statement)
        except psycopg.Error as error:
            raise PredictionStoreUnavailable(
                "Could not initialize prediction tables"
            ) from error

    def upsert_thresholds(
        self,
        thresholds: Sequence[dict[str, object]],
        source: str,
    ) -> None:
        if not thresholds:
            raise ValueError("At least one station threshold is required")
        self.ensure_schema()
        statement = """
            INSERT INTO station_discharge_thresholds
                (station_id, source, p90_discharge, p95_discharge, p99_discharge,
                 history_count, history_start, history_end, computed_at)
            VALUES (%s, %s, %s, %s, %s, %s, %s, %s, NOW())
            ON CONFLICT (station_id, source)
            DO UPDATE SET
                p90_discharge = EXCLUDED.p90_discharge,
                p95_discharge = EXCLUDED.p95_discharge,
                p99_discharge = EXCLUDED.p99_discharge,
                history_count = EXCLUDED.history_count,
                history_start = EXCLUDED.history_start,
                history_end = EXCLUDED.history_end,
                computed_at = EXCLUDED.computed_at
        """
        values = [
            (
                row["station_id"],
                source,
                row["p90_discharge"],
                row["p95_discharge"],
                row["p99_discharge"],
                row["history_count"],
                row["history_start"],
                row["history_end"],
            )
            for row in thresholds
        ]
        try:
            with self._connect() as connection:
                with connection.cursor() as cursor:
                    cursor.executemany(statement, values)
        except psycopg.Error as error:
            raise PredictionStoreUnavailable(
                "Could not save station discharge thresholds"
            ) from error

    def read_thresholds(
        self,
        station_id: str,
        source: str,
    ) -> dict[str, object] | None:
        self.ensure_schema()
        try:
            with self._connect() as connection:
                row = connection.execute(
                    """
                        SELECT p90_discharge, p95_discharge, p99_discharge,
                               history_count,
                               history_start, history_end
                        FROM station_discharge_thresholds
                        WHERE station_id = %s AND source = %s
                    """,
                    (station_id, source),
                ).fetchone()
        except psycopg.Error as error:
            raise PredictionStoreUnavailable(
                "Could not read station discharge thresholds"
            ) from error
        if row is None:
            return None
        return {
            "p90_discharge": row[0],
            "p95_discharge": row[1],
            "p99_discharge": row[2],
            "history_count": row[3],
            "history_start": row[4],
            "history_end": row[5],
        }

    def read_prediction_inputs(
        self,
        station_id: str,
        as_of: date,
    ) -> dict[str, object]:
        self.ensure_schema()
        try:
            with self._connect() as connection:
                with connection.cursor() as cursor:
                    cursor.execute(
                        """
                            SELECT "date", discharge, source, data_kind,
                                   fetched_at, is_stale
                            FROM live_observations
                            WHERE station_id = %s
                              AND data_kind = 'SIMULATED_GLOFAS'
                              AND "date" <= %s
                            ORDER BY "date" DESC, fetched_at DESC
                            LIMIT 1
                        """,
                        (station_id, as_of),
                    )
                    current_row = cursor.fetchone()
                    cursor.execute(
                        """
                            SELECT "date", discharge, source, data_kind,
                                   fetched_at, is_stale
                            FROM live_observations
                            WHERE station_id = %s
                              AND data_kind = 'SIMULATED_GLOFAS'
                              AND "date" >= %s - 7
                              AND "date" <= %s
                            ORDER BY "date"
                        """,
                        (station_id, as_of, as_of),
                    )
                    discharge_rows = cursor.fetchall()
                    cursor.execute(
                        """
                            SELECT "date", rainfall_mm, source, data_kind,
                                   fetched_at, is_stale
                            FROM live_observations
                            WHERE station_id = %s
                              AND data_kind = 'REANALYSIS'
                              AND "date" >= %s - 7
                              AND "date" <= %s
                            ORDER BY "date"
                        """,
                        (station_id, as_of, as_of),
                    )
                    rainfall_rows = cursor.fetchall()
                    cursor.execute(
                        """
                            SELECT MAX(issued_at)
                            FROM rainfall_forecasts
                            WHERE station_id = %s
                              AND data_kind = 'FORECAST'
                        """,
                        (station_id,),
                    )
                    latest_issue = cursor.fetchone()[0]
                    forecast_rows = []
                    if latest_issue is not None:
                        cursor.execute(
                            """
                                SELECT forecast_date, issued_at, rainfall_mm,
                                       source, data_kind, is_stale
                                FROM rainfall_forecasts
                                WHERE station_id = %s
                                  AND data_kind = 'FORECAST'
                                  AND issued_at = %s
                                  AND forecast_date > %s
                                  AND forecast_date <= %s + 7
                                ORDER BY forecast_date
                            """,
                            (station_id, latest_issue, as_of, as_of),
                        )
                        forecast_rows = cursor.fetchall()
        except psycopg.Error as error:
            raise PredictionStoreUnavailable(
                "Could not read current station prediction inputs"
            ) from error

        return {
            "current_discharge": self._discharge_record(current_row),
            "recent_discharge": [
                self._discharge_record(row) for row in discharge_rows
            ],
            "recent_rainfall": [
                self._rainfall_record(row) for row in rainfall_rows
            ],
            "rainfall_forecasts": [
                self._forecast_record(row) for row in forecast_rows
            ],
        }

    def read_latest_discharges(
        self,
        station_ids: Sequence[str],
        as_of: date,
    ) -> dict[str, dict[str, object]]:
        self.ensure_schema()
        if not station_ids:
            return {}
        try:
            with self._connect() as connection:
                rows = connection.execute(
                    """
                        SELECT DISTINCT ON (station_id)
                               station_id, "date", discharge, source, data_kind,
                               fetched_at, is_stale
                        FROM live_observations
                        WHERE station_id = ANY(%s)
                          AND data_kind = 'SIMULATED_GLOFAS'
                          AND "date" <= %s
                        ORDER BY station_id, "date" DESC, fetched_at DESC
                    """,
                    (list(station_ids), as_of),
                ).fetchall()
        except psycopg.Error as error:
            raise PredictionStoreUnavailable(
                "Could not read current station discharge values"
            ) from error
        return {
            row[0]: {
                "date": row[1],
                "discharge": row[2],
                "source": row[3],
                "data_kind": row[4],
                "fetched_at": row[5],
                "is_stale": row[6],
            }
            for row in rows
        }

    def _connect(self):
        return psycopg.connect(
            self._database_url,
            connect_timeout=self._connect_timeout,
        )

    @staticmethod
    def _discharge_record(row) -> dict[str, object] | None:
        if row is None:
            return None
        return {
            "date": row[0],
            "discharge": row[1],
            "source": row[2],
            "data_kind": row[3],
            "fetched_at": row[4],
            "is_stale": row[5],
        }

    @staticmethod
    def _rainfall_record(row) -> dict[str, object]:
        return {
            "date": row[0],
            "rainfall_mm": row[1],
            "source": row[2],
            "data_kind": row[3],
            "fetched_at": row[4],
            "is_stale": row[5],
        }

    @staticmethod
    def _forecast_record(row) -> dict[str, object]:
        return {
            "forecast_date": row[0],
            "issued_at": row[1],
            "rainfall_mm": row[2],
            "source": row[3],
            "data_kind": row[4],
            "is_stale": row[5],
        }
