import os
import unittest
from datetime import date, datetime, timedelta, timezone
from unittest.mock import patch
from urllib.parse import quote

import httpx
from fastapi.testclient import TestClient

os.environ["LIVE_FEED_SCHEDULER_ENABLED"] = "false"

from src import api
from src.live_feed.errors import DataSourceError
from src.live_feed.job import LiveFeedJob
from src.live_feed.models import DailyValue, StationFeed, StationLocation
from src.live_feed.open_meteo import (
    ARCHIVE_URL,
    FLOOD_URL,
    FORECAST_URL,
    OpenMeteoAdapter,
)


class OpenMeteoAdapterTests(unittest.TestCase):
    def test_fetches_batched_reanalysis_forecast_and_glofas_data(self):
        as_of = date(2026, 12, 7)
        observation_dates = [
            (as_of - timedelta(days=offset)).isoformat()
            for offset in range(6, -1, -1)
        ]
        forecast_dates = [
            (as_of + timedelta(days=offset)).isoformat()
            for offset in range(7)
        ]
        discharge_dates = [
            (as_of - timedelta(days=offset)).isoformat()
            for offset in range(3, -1, -1)
        ]
        requested_urls = []

        def response_for(request):
            requested_urls.append(request.url)
            if request.url.path.endswith("/archive"):
                dates = observation_dates
                variable = "rain_sum"
                base_value = 1.0
            elif request.url.path.endswith("/forecast"):
                dates = forecast_dates
                variable = "rain_sum"
                base_value = 2.0
            elif request.url.path.endswith("/flood"):
                dates = discharge_dates
                variable = "river_discharge"
                base_value = 30.0
            else:
                raise AssertionError(f"Unexpected provider URL: {request.url}")

            payload = [
                {
                    "daily": {
                        "time": dates,
                        variable: [base_value + index for index in range(len(dates))],
                    }
                },
                {
                    "daily": {
                        "time": dates,
                        variable: [base_value + 10 + index for index in range(len(dates))],
                    }
                },
            ]
            return httpx.Response(200, json=payload, request=request)

        client = httpx.Client(transport=httpx.MockTransport(response_for))
        adapter = OpenMeteoAdapter(client=client, sleep=lambda _delay: None)
        stations = [
            StationLocation("Station A", 19.4, 73.1),
            StationLocation("Station B", 19.5, 73.2),
        ]

        feeds = adapter.fetch_batch(stations, as_of)

        self.assertEqual(len(feeds), 2)
        self.assertEqual([feed.station_id for feed in feeds], [
            "Station A",
            "Station B",
        ])
        self.assertEqual(feeds[0].rainfall_reanalysis[0].value, 1.0)
        self.assertEqual(feeds[1].rainfall_reanalysis[0].value, 11.0)
        self.assertEqual(len(feeds[0].rainfall_forecast), 7)
        self.assertEqual(feeds[0].rainfall_forecast[0].date, as_of)
        self.assertEqual(feeds[0].simulated_discharge.value, 33.0)
        self.assertEqual(len(requested_urls), 3)
        self.assertEqual(
            requested_urls[0].params["latitude"],
            "19.400000,19.500000",
        )

    def test_retries_rate_limit_using_retry_after(self):
        attempts = 0
        sleeps = []
        as_of = date(2026, 12, 7)
        dates = [(as_of + timedelta(days=offset)).isoformat() for offset in range(7)]

        def response_for(request):
            nonlocal attempts
            if request.url.path.endswith("/archive"):
                attempts += 1
                if attempts == 1:
                    return httpx.Response(
                        429,
                        headers={"Retry-After": "2"},
                        request=request,
                    )
            if request.url.path.endswith("/flood"):
                response_dates = [
                    (as_of - timedelta(days=offset)).isoformat()
                    for offset in range(3, -1, -1)
                ]
                variable = "river_discharge"
                values = [1, 2, 3, 4]
            else:
                response_dates = dates
                variable = "rain_sum"
                values = [1] * 7
            return httpx.Response(
                200,
                json={
                    "daily": {
                        "time": response_dates,
                        variable: values,
                    }
                },
                request=request,
            )

        client = httpx.Client(transport=httpx.MockTransport(response_for))
        adapter = OpenMeteoAdapter(client=client, sleep=sleeps.append)

        adapter.fetch_batch(
            [StationLocation("Station A", 19.4, 73.1)],
            as_of,
        )

        self.assertEqual(attempts, 2)
        self.assertEqual(sleeps, [2.0])


class LiveFeedJobTests(unittest.TestCase):
    def setUp(self):
        self.now = datetime(2026, 12, 7, tzinfo=timezone.utc)
        self.stations = [
            StationLocation("Station A", 19.4, 73.1),
            StationLocation("Station B", 19.5, 73.2),
            StationLocation("Station C", 19.6, 73.3),
        ]
        self.store = FakeStore()

    def test_refresh_batches_stations_and_marks_omitted_values_missing(self):
        adapter = FakeAdapter()
        job = LiveFeedJob(adapter, self.store, batch_size=2)

        job.refresh(self.stations, self.now)

        self.assertEqual(adapter.batch_sizes, [2, 1])
        self.assertEqual(len(self.store.saved_feeds), 2)
        self.assertEqual(self.store.missing_station_ids, ["Station C"])

    def test_provider_failure_marks_batch_stale_and_continues(self):
        adapter = FakeAdapter(fail=True)
        job = LiveFeedJob(adapter, self.store, batch_size=2)

        job.refresh(self.stations[:2], self.now)

        self.assertEqual(self.store.missing_station_ids, [
            "Station A",
            "Station B",
        ])
        self.assertEqual(self.store.saved_feeds, [])


class LiveStationEndpointTests(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.client = TestClient(api.app)

    def test_live_endpoint_labels_sources_and_reports_staleness(self):
        station_id = api.get_stations()[0]["station"]
        row_date = date(2026, 12, 7)
        fetched_at = datetime(2026, 12, 7, tzinfo=timezone.utc)
        feed = {
            "latest_rainfall": {
                "date": row_date,
                "rainfall_mm": None,
                "source": "open-meteo.com",
                "data_kind": "REANALYSIS",
                "fetched_at": fetched_at,
                "is_stale": True,
            },
            "available_rainfall": {
                "date": row_date - timedelta(days=1),
                "rainfall_mm": 4.5,
                "source": "open-meteo.com",
                "data_kind": "REANALYSIS",
                "fetched_at": fetched_at,
                "is_stale": False,
            },
            "latest_discharge": {
                "date": row_date,
                "discharge": 55.25,
                "source": "open-meteo.com",
                "data_kind": "SIMULATED_GLOFAS",
                "fetched_at": fetched_at,
                "is_stale": False,
            },
            "available_discharge": {
                "date": row_date,
                "discharge": 55.25,
                "source": "open-meteo.com",
                "data_kind": "SIMULATED_GLOFAS",
                "fetched_at": fetched_at,
                "is_stale": False,
            },
            "forecast": [{
                "forecast_date": row_date,
                "issued_at": fetched_at,
                "rainfall_mm": 8.0,
                "source": "open-meteo.com",
                "data_kind": "FORECAST",
                "is_stale": False,
            }],
        }
        with patch.object(api.live_store, "read_station", return_value=feed):
            response = self.client.get(
                f"/live/stations/{quote(station_id, safe='')}"
            )

        self.assertEqual(response.status_code, 200)
        body = response.json()
        self.assertIsNone(body["model_reanalysis_rainfall"]["rainfall_mm"])
        self.assertTrue(body["model_reanalysis_rainfall"]["is_stale"])
        self.assertEqual(
            body["latest_available_model_reanalysis_rainfall"]["rainfall_mm"],
            4.5,
        )
        self.assertEqual(
            body["simulated_discharge"]["data_kind"],
            "SIMULATED_GLOFAS",
        )
        self.assertEqual(body["rainfall_forecast"][0]["data_kind"], "FORECAST")

    def test_unknown_station_returns_not_found_without_database_access(self):
        with patch.object(api.live_store, "read_station") as read_station:
            response = self.client.get("/live/stations/not-a-station")

        self.assertEqual(response.status_code, 404)
        read_station.assert_not_called()


class FakeStore:
    def __init__(self):
        self.saved_feeds = []
        self.missing_station_ids = []
        self.mapped_station_ids = []

    def ensure_schema(self):
        pass

    def upsert_station_mappings(self, stations, source):
        self.mapped_station_ids.extend(station.station_id for station in stations)

    def save_feeds(self, feeds, source, fetched_at):
        self.saved_feeds.extend(feeds)

    def mark_batch_missing(self, stations, source, as_of, fetched_at):
        self.missing_station_ids.extend(station.station_id for station in stations)


class FakeAdapter:
    source = "open-meteo.com"

    def __init__(self, fail=False):
        self.batch_sizes = []
        self.fail = fail

    def fetch_batch(self, stations, as_of):
        self.batch_sizes.append(len(stations))
        if self.fail:
            raise DataSourceError("mock provider failure")
        if len(self.batch_sizes) > 1:
            return []
        day = DailyValue(as_of, 1.0)
        return [
            StationFeed(
                station_id=station.station_id,
                rainfall_reanalysis=(day,),
                simulated_discharge=day,
                rainfall_forecast=(day,),
            )
            for station in stations
        ]


if __name__ == "__main__":
    unittest.main()
