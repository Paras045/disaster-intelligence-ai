import logging
import math
import time
from datetime import date, datetime, timedelta, timezone
from email.utils import parsedate_to_datetime
from typing import Callable, Sequence

import httpx

from .errors import DataSourceError
from .models import DailyValue, StationFeed, StationLocation

LOGGER = logging.getLogger(__name__)

ARCHIVE_URL = "https://archive-api.open-meteo.com/v1/archive"
FORECAST_URL = "https://api.open-meteo.com/v1/forecast"
FLOOD_URL = "https://flood-api.open-meteo.com/v1/flood"


class OpenMeteoAdapter:
    source = "open-meteo.com"

    def __init__(
        self,
        client: httpx.Client | None = None,
        timeout_seconds: float = 10,
        max_attempts: int = 3,
        backoff_seconds: float = 1,
        sleep: Callable[[float], None] = time.sleep,
    ):
        self._client = client or httpx.Client(
            headers={"User-Agent": "DisasterIntelligencePlatform/0.1"}
        )
        self._owns_client = client is None
        self._timeout_seconds = timeout_seconds
        self._max_attempts = max(1, max_attempts)
        self._backoff_seconds = max(0, backoff_seconds)
        self._sleep = sleep

    def close(self) -> None:
        if self._owns_client:
            self._client.close()

    def fetch_batch(
        self,
        stations: Sequence[StationLocation],
        as_of: date,
    ) -> list[StationFeed]:
        if not stations:
            return []
        if any(not self._has_valid_coordinates(station) for station in stations):
            raise DataSourceError("Open-Meteo batches require valid coordinates")

        coordinates = self._coordinate_params(stations)
        observation_dates = tuple(
            as_of - timedelta(days=offset)
            for offset in range(6, -1, -1)
        )
        forecast_dates = tuple(
            as_of + timedelta(days=offset)
            for offset in range(7)
        )

        archive_responses = self._location_responses(
            self._get_json(
                ARCHIVE_URL,
                {
                    **coordinates,
                    "daily": "rain_sum",
                    "start_date": observation_dates[0].isoformat(),
                    "end_date": observation_dates[-1].isoformat(),
                    "timezone": "GMT",
                },
            ),
            len(stations),
        )
        forecast_responses = self._location_responses(
            self._get_json(
                FORECAST_URL,
                {
                    **coordinates,
                    "daily": "rain_sum",
                    "forecast_days": 7,
                    "timezone": "GMT",
                },
            ),
            len(stations),
        )
        flood_responses = self._location_responses(
            self._get_json(
                FLOOD_URL,
                {
                    **coordinates,
                    "daily": "river_discharge",
                    "past_days": 3,
                    "forecast_days": 1,
                    "timezone": "GMT",
                },
            ),
            len(stations),
        )

        feeds = []
        for station, archive, forecast, flood in zip(
            stations,
            archive_responses,
            forecast_responses,
            flood_responses,
        ):
            rainfall = self._daily_values(
                archive,
                "rain_sum",
                observation_dates,
            )
            rainfall_forecast = self._daily_values(
                forecast,
                "rain_sum",
                forecast_dates,
            )
            discharge_values = self._daily_values(
                flood,
                "river_discharge",
                tuple(
                    as_of - timedelta(days=offset)
                    for offset in range(3, -1, -1)
                ),
            )
            latest_discharge = next(
                (
                    value
                    for value in reversed(discharge_values)
                    if value.date <= as_of
                ),
                DailyValue(as_of, None),
            )
            feeds.append(StationFeed(
                station_id=station.station_id,
                rainfall_reanalysis=rainfall,
                simulated_discharge=latest_discharge,
                rainfall_forecast=rainfall_forecast,
            ))
        return feeds

    def _get_json(self, url: str, params: dict[str, object]) -> object:
        for attempt in range(1, self._max_attempts + 1):
            try:
                response = self._client.get(
                    url,
                    params=params,
                    timeout=self._timeout_seconds,
                )
            except httpx.RequestError as error:
                if attempt == self._max_attempts:
                    raise DataSourceError(
                        f"Open-Meteo request failed after {attempt} attempts"
                    ) from error
                delay = self._backoff_seconds * (2 ** (attempt - 1))
                LOGGER.warning(
                    "Open-Meteo request error; retrying attempt %s/%s in %.1f seconds",
                    attempt + 1,
                    self._max_attempts,
                    delay,
                )
                self._sleep(delay)
                continue

            if response.status_code == 429 or response.status_code >= 500:
                if attempt == self._max_attempts:
                    raise DataSourceError(
                        "Open-Meteo returned retryable HTTP status "
                        f"{response.status_code} after {attempt} attempts"
                    )
                delay = self._retry_after(response, attempt)
                LOGGER.warning(
                    "Open-Meteo returned HTTP %s; retrying attempt %s/%s in %.1f seconds",
                    response.status_code,
                    attempt + 1,
                    self._max_attempts,
                    delay,
                )
                self._sleep(delay)
                continue

            if response.is_error:
                raise DataSourceError(
                    f"Open-Meteo returned HTTP status {response.status_code}"
                )
            try:
                return response.json()
            except ValueError as error:
                raise DataSourceError(
                    "Open-Meteo returned invalid JSON"
                ) from error

        raise DataSourceError("Open-Meteo request exhausted its retries")

    def _retry_after(self, response: httpx.Response, attempt: int) -> float:
        retry_after = response.headers.get("Retry-After")
        if retry_after:
            try:
                return max(0, float(retry_after))
            except ValueError:
                try:
                    retry_time = parsedate_to_datetime(retry_after)
                    if retry_time.tzinfo is None:
                        retry_time = retry_time.replace(tzinfo=timezone.utc)
                    return max(
                        0,
                        (retry_time - datetime.now(timezone.utc)).total_seconds(),
                    )
                except (TypeError, ValueError, OverflowError):
                    LOGGER.warning("Ignoring malformed Retry-After header")
        return self._backoff_seconds * (2 ** (attempt - 1))

    @staticmethod
    def _location_responses(payload: object, expected_count: int) -> list[dict]:
        if isinstance(payload, dict):
            responses = [payload]
        elif isinstance(payload, list) and all(
            isinstance(item, dict) for item in payload
        ):
            responses = payload
        else:
            raise DataSourceError("Open-Meteo returned an unexpected response")
        if len(responses) != expected_count:
            raise DataSourceError(
                "Open-Meteo returned "
                f"{len(responses)} locations for {expected_count} stations"
            )
        return responses

    @staticmethod
    def _daily_values(
        response: dict,
        variable: str,
        expected_dates: Sequence[date],
    ) -> tuple[DailyValue, ...]:
        daily = response.get("daily")
        if not isinstance(daily, dict):
            raise DataSourceError("Open-Meteo response has no daily values")
        dates = daily.get("time")
        values = daily.get(variable)
        if not isinstance(dates, list) or not isinstance(values, list):
            raise DataSourceError(
                f"Open-Meteo response is missing daily {variable}"
            )
        if len(dates) != len(values):
            raise DataSourceError(
                f"Open-Meteo returned mismatched {variable} dates and values"
            )

        values_by_date = {}
        try:
            for value_date, value in zip(dates, values):
                parsed_date = date.fromisoformat(value_date)
                numeric_value = None if value is None else float(value)
                if numeric_value is not None and not math.isfinite(numeric_value):
                    numeric_value = None
                values_by_date[parsed_date] = numeric_value
        except (TypeError, ValueError) as error:
            raise DataSourceError(
                f"Open-Meteo returned invalid daily {variable} data"
            ) from error

        return tuple(
            DailyValue(value_date, values_by_date.get(value_date))
            for value_date in expected_dates
        )

    @staticmethod
    def _coordinate_params(
        stations: Sequence[StationLocation],
    ) -> dict[str, str]:
        return {
            "latitude": ",".join(f"{station.latitude:.6f}" for station in stations),
            "longitude": ",".join(
                f"{station.longitude:.6f}" for station in stations
            ),
        }

    @staticmethod
    def _has_valid_coordinates(station: StationLocation) -> bool:
        if not station.has_coordinates:
            return False
        assert station.latitude is not None
        assert station.longitude is not None
        return (
            math.isfinite(station.latitude)
            and math.isfinite(station.longitude)
            and -90 <= station.latitude <= 90
            and -180 <= station.longitude <= 180
        )
