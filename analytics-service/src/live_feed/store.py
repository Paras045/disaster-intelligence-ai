import threading
from datetime import date, datetime
from pathlib import Path
from typing import Sequence

import psycopg

from .errors import LiveStoreUnavailable
from .models import StationFeed, StationLocation

SCHEMA_FILE = Path(__file__).with_name("schema.sql")

UPSERT_OBSERVATION = """
    INSERT INTO live_observations
        (station_id, "date", rainfall_mm, discharge, source, fetched_at,
         data_kind, is_stale)
    VALUES (%s, %s, %s, %s, %s, %s, %s, %s)
    ON CONFLICT (station_id, "date", data_kind, source)
    DO UPDATE SET
        rainfall_mm = EXCLUDED.rainfall_mm,
        discharge = EXCLUDED.discharge,
        fetched_at = EXCLUDED.fetched_at,
        is_stale = EXCLUDED.is_stale
"""

UPSERT_FORECAST = """
    INSERT INTO rainfall_forecasts
        (station_id, forecast_date, issued_at, rainfall_mm, source,
         data_kind, is_stale)
    VALUES (%s, %s, %s, %s, %s, %s, %s)
    ON CONFLICT
        (station_id, forecast_date, issued_at, source, data_kind)
    DO UPDATE SET
        rainfall_mm = EXCLUDED.rainfall_mm,
        is_stale = EXCLUDED.is_stale
"""

UPSERT_MISSING_OBSERVATION = """
    INSERT INTO live_observations
        (station_id, "date", rainfall_mm, discharge, source, fetched_at,
         data_kind, is_stale)
    VALUES (%s, %s, NULL, NULL, %s, %s, %s, TRUE)
    ON CONFLICT (station_id, "date", data_kind, source)
    DO UPDATE SET is_stale = TRUE
"""


class PostgresLiveStore:
    def __init__(self, database_url: str, connect_timeout: int = 5):
        self._database_url = database_url
        self._connect_timeout = connect_timeout
        self._schema_ready = False
        self._schema_lock = threading.Lock()

    def ensure_schema(self) -> None:
        if self._schema_ready:
            return
        with self._schema_lock:
            if self._schema_ready:
                return
            schema = SCHEMA_FILE.read_text(encoding="utf-8")
            try:
                with self._connect() as connection:
                    for statement in schema.split(";"):
                        if statement.strip():
                            connection.execute(statement)
            except psycopg.Error as error:
                raise LiveStoreUnavailable(
                    "Could not initialize live feed tables"
                ) from error
            self._schema_ready = True

    def upsert_station_mappings(
        self,
        stations: Sequence[StationLocation],
        source: str,
    ) -> None:
        if not stations:
            return
        self.ensure_schema()
        statement = """
            INSERT INTO live_station_mappings
                (station_id, source, provider_station_id, latitude, longitude)
            VALUES (%s, %s, %s, %s, %s)
            ON CONFLICT (station_id, source)
            DO UPDATE SET
                provider_station_id = EXCLUDED.provider_station_id,
                latitude = EXCLUDED.latitude,
                longitude = EXCLUDED.longitude,
                updated_at = NOW()
        """
        values = [
            (
                station.station_id,
                source,
                None,
                station.latitude,
                station.longitude,
            )
            for station in stations
        ]
        try:
            with self._connect() as connection:
                with connection.cursor() as cursor:
                    cursor.executemany(statement, values)
        except psycopg.Error as error:
            raise LiveStoreUnavailable(
                "Could not update live station mappings"
            ) from error

    def save_feeds(
        self,
        feeds: Sequence[StationFeed],
        source: str,
        fetched_at: datetime,
    ) -> None:
        if not feeds:
            return
        self.ensure_schema()
        observation_rows = []
        forecast_rows = []
        for feed in feeds:
            observation_rows.extend(
                (
                    feed.station_id,
                    item.date,
                    item.value,
                    None,
                    source,
                    fetched_at,
                    "REANALYSIS",
                    item.value is None,
                )
                for item in feed.rainfall_reanalysis
            )
            discharge = feed.simulated_discharge
            observation_rows.append((
                feed.station_id,
                discharge.date,
                None,
                discharge.value,
                source,
                fetched_at,
                "SIMULATED_GLOFAS",
                discharge.value is None,
            ))
            forecast_rows.extend(
                (
                    feed.station_id,
                    item.date,
                    fetched_at,
                    item.value,
                    source,
                    "FORECAST",
                    item.value is None,
                )
                for item in feed.rainfall_forecast
            )

        try:
            with self._connect() as connection:
                with connection.cursor() as cursor:
                    cursor.executemany(UPSERT_OBSERVATION, observation_rows)
                    cursor.executemany(UPSERT_FORECAST, forecast_rows)
        except psycopg.Error as error:
            raise LiveStoreUnavailable(
                "Could not persist live feed values"
            ) from error

    def mark_batch_missing(
        self,
        stations: Sequence[StationLocation],
        source: str,
        as_of: date,
        fetched_at: datetime,
    ) -> None:
        if not stations:
            return
        self.ensure_schema()
        observation_rows = []
        for station in stations:
            for data_kind in ("REANALYSIS", "SIMULATED_GLOFAS"):
                observation_rows.append((
                    station.station_id,
                    as_of,
                    source,
                    fetched_at,
                    data_kind,
                ))

        try:
            with self._connect() as connection:
                with connection.cursor() as cursor:
                    cursor.executemany(
                        UPSERT_MISSING_OBSERVATION,
                        observation_rows,
                    )
                    for station in stations:
                        cursor.execute(
                            """
                                UPDATE live_observations
                                SET is_stale = TRUE
                                WHERE station_id = %s AND source = %s
                                  AND data_kind IN (
                                      'REANALYSIS', 'SIMULATED_GLOFAS'
                                  )
                                  AND "date" = (
                                      SELECT MAX("date")
                                      FROM live_observations
                                      WHERE station_id = %s AND source = %s
                                        AND data_kind IN (
                                            'REANALYSIS', 'SIMULATED_GLOFAS'
                                        )
                                  )
                            """,
                            (
                                station.station_id,
                                source,
                                station.station_id,
                                source,
                            ),
                        )
                        cursor.execute(
                            """
                                UPDATE rainfall_forecasts
                                SET is_stale = TRUE
                                WHERE station_id = %s AND source = %s
                                  AND issued_at = (
                                      SELECT MAX(issued_at)
                                      FROM rainfall_forecasts
                                      WHERE station_id = %s AND source = %s
                                  )
                            """,
                            (
                                station.station_id,
                                source,
                                station.station_id,
                                source,
                            ),
                        )
        except psycopg.Error as error:
            raise LiveStoreUnavailable(
                "Could not persist missing live feed values"
            ) from error

    def read_station(self, station_id: str, source: str) -> dict:
        self.ensure_schema()
        try:
            with self._connect() as connection:
                with connection.cursor() as cursor:
                    latest_rainfall = self._fetch_one(
                        cursor,
                        """
                            SELECT "date", rainfall_mm, source, data_kind,
                                   fetched_at, is_stale
                            FROM live_observations
                            WHERE station_id = %s AND source = %s
                              AND data_kind = 'REANALYSIS'
                            ORDER BY "date" DESC
                            LIMIT 1
                        """,
                        (station_id, source),
                    )
                    available_rainfall = self._fetch_one(
                        cursor,
                        """
                            SELECT "date", rainfall_mm, source, data_kind,
                                   fetched_at, is_stale
                            FROM live_observations
                            WHERE station_id = %s AND source = %s
                              AND data_kind = 'REANALYSIS'
                              AND rainfall_mm IS NOT NULL
                            ORDER BY "date" DESC
                            LIMIT 1
                        """,
                        (station_id, source),
                    )
                    latest_discharge = self._fetch_one(
                        cursor,
                        """
                            SELECT "date", discharge, source, data_kind,
                                   fetched_at, is_stale
                            FROM live_observations
                            WHERE station_id = %s AND source = %s
                              AND data_kind = 'SIMULATED_GLOFAS'
                            ORDER BY "date" DESC
                            LIMIT 1
                        """,
                        (station_id, source),
                    )
                    available_discharge = self._fetch_one(
                        cursor,
                        """
                            SELECT "date", discharge, source, data_kind,
                                   fetched_at, is_stale
                            FROM live_observations
                            WHERE station_id = %s AND source = %s
                              AND data_kind = 'SIMULATED_GLOFAS'
                              AND discharge IS NOT NULL
                            ORDER BY "date" DESC
                            LIMIT 1
                        """,
                        (station_id, source),
                    )
                    issue = self._fetch_one(
                        cursor,
                        """
                            SELECT MAX(issued_at)
                            FROM rainfall_forecasts
                            WHERE station_id = %s AND source = %s
                              AND data_kind = 'FORECAST'
                        """,
                        (station_id, source),
                    )
                    forecasts = []
                    if issue and issue[0] is not None:
                        cursor.execute(
                            """
                                SELECT forecast_date, issued_at, rainfall_mm,
                                       source, data_kind, is_stale
                                FROM rainfall_forecasts
                                WHERE station_id = %s AND source = %s
                                  AND issued_at = %s
                                  AND data_kind = 'FORECAST'
                                ORDER BY forecast_date
                            """,
                            (station_id, source, issue[0]),
                        )
                        forecasts = [
                            self._forecast_record(row)
                            for row in cursor.fetchall()
                        ]
        except psycopg.Error as error:
            raise LiveStoreUnavailable(
                "Could not read live station data"
            ) from error

        return {
            "latest_rainfall": self._observation_record(latest_rainfall),
            "available_rainfall": self._observation_record(available_rainfall),
            "latest_discharge": self._discharge_record(latest_discharge),
            "available_discharge": self._discharge_record(available_discharge),
            "forecast": forecasts,
        }

    def _connect(self):
        return psycopg.connect(
            self._database_url,
            connect_timeout=self._connect_timeout,
        )

    @staticmethod
    def _fetch_one(cursor, statement: str, params: tuple):
        cursor.execute(statement, params)
        return cursor.fetchone()

    @staticmethod
    def _observation_record(row) -> dict | None:
        if row is None:
            return None
        return {
            "date": row[0],
            "rainfall_mm": row[1],
            "source": row[2],
            "data_kind": row[3],
            "fetched_at": row[4],
            "is_stale": row[5],
        }

    @staticmethod
    def _discharge_record(row) -> dict | None:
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
    def _forecast_record(row) -> dict:
        return {
            "forecast_date": row[0],
            "issued_at": row[1],
            "rainfall_mm": row[2],
            "source": row[3],
            "data_kind": row[4],
            "is_stale": row[5],
        }
