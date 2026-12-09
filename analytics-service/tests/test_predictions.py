import os
import unittest
from datetime import date, datetime, timedelta, timezone
from unittest.mock import patch
from urllib.parse import quote

import numpy as np
import pandas as pd
from fastapi.testclient import TestClient

os.environ["LIVE_FEED_SCHEDULER_ENABLED"] = "false"

from src import api
from src.forecasting.prediction import (
    DischargePredictionService,
    build_current_features,
    classify_daily_flow,
    compute_station_thresholds,
)
from src.triggers import FloodTriggerConfig


class HighFlowThresholdTests(unittest.TestCase):
    def test_station_thresholds_use_daily_discharge_history(self):
        history = pd.DataFrame({
            "station": ["River A"] * 4,
            "date": pd.to_datetime([
                "2024-01-01",
                "2024-01-01",
                "2024-01-02",
                "2024-01-03",
            ]),
            "discharge": [10.0, 20.0, 30.0, 40.0],
        })

        thresholds = compute_station_thresholds(history)

        self.assertEqual(len(thresholds), 1)
        self.assertEqual(thresholds[0]["history_count"], 3)
        self.assertEqual(thresholds[0]["p90_discharge"], 38.0)
        self.assertEqual(thresholds[0]["p95_discharge"], 39.0)

    def test_thresholds_map_strictly_to_shared_trigger_levels(self):
        config = FloodTriggerConfig()
        self.assertEqual(classify_daily_flow(90, 90, 100, 120, 0, config), "NONE")
        self.assertEqual(
            classify_daily_flow(90.1, 90, 100, 120, 0, config),
            "TRIGGER_1",
        )
        self.assertEqual(
            classify_daily_flow(100.1, 90, 100, 120, 0, config),
            "TRIGGER_2",
        )
        self.assertEqual(
            classify_daily_flow(120.1, 90, 100, 120, 0, config),
            "TRIGGER_3",
        )


class CurrentPredictionFeatureTests(unittest.TestCase):
    def test_live_observations_and_recent_rainfall_form_current_features(self):
        current_date = date(2026, 12, 7)
        current = {
            "date": current_date,
            "discharge": 50.0,
        }
        recent_discharge = [
            {"date": current_date - timedelta(days=1), "discharge": 40.0},
            {"date": current_date - timedelta(days=2), "discharge": 30.0},
            {"date": current_date - timedelta(days=3), "discharge": 20.0},
            {"date": current_date - timedelta(days=7), "discharge": 10.0},
        ]
        recent_rainfall = [
            {
                "date": current_date - timedelta(days=offset),
                "rainfall_mm": float(offset),
            }
            for offset in range(1, 8)
        ]

        features, origin = build_current_features(
            "River A",
            current,
            recent_discharge,
            recent_rainfall,
        )

        self.assertEqual(origin, current_date)
        self.assertEqual(features.iloc[0]["discharge_today"], 50.0)
        self.assertEqual(features.iloc[0]["discharge_lag_1d"], 40.0)
        self.assertEqual(features.iloc[0]["discharge_lag_7d"], 10.0)
        self.assertEqual(features.iloc[0]["rainfall_sum_1d"], 1.0)
        self.assertEqual(features.iloc[0]["rainfall_sum_3d"], 6.0)
        self.assertEqual(features.iloc[0]["rainfall_sum_7d"], 28.0)


class DischargePredictionServiceTests(unittest.TestCase):
    def setUp(self):
        self.now = datetime(2026, 12, 7, 18, tzinfo=timezone.utc)
        self.current = {
            "date": date(2026, 12, 7),
            "discharge": 50.0,
            "source": "open-meteo.com",
            "data_kind": "SIMULATED_GLOFAS",
            "fetched_at": self.now - timedelta(minutes=5),
            "is_stale": False,
        }
        self.bundle = {
            "metadata": {
                "model_name": "river_discharge_hist_gradient_boosting",
                "version": "1.0.0",
                "training_date": "2026-12-07",
                "fitted_feature_columns_by_horizon": {
                    str(horizon): [
                        "station",
                        "discharge_today",
                        "day_of_year",
                    ]
                    for horizon in range(1, 8)
                },
                "metrics": {
                    "per_station_horizon": [
                        {
                            "station": "River A",
                            "horizon_days": horizon,
                            "mae_hist_gradient_boosting": 5.0,
                        }
                        for horizon in range(1, 8)
                    ],
                    "macro_summary": [
                        {
                            "horizon_days": horizon,
                            "mae_macro_hist_gradient_boosting": 6.0,
                        }
                        for horizon in range(1, 8)
                    ],
                },
            },
            "models": {
                horizon: FakeModel(
                    90.0 if horizon == 1
                    else 90.1 if horizon == 2
                    else 100.1 if horizon == 3
                    else 50.0
                )
                for horizon in range(1, 8)
            },
        }
        self.inputs = {
            "current_discharge": self.current,
            "recent_discharge": [],
            "recent_rainfall": [],
            "rainfall_forecasts": [{
                "forecast_date": date(2026, 12, 8),
                "issued_at": self.now - timedelta(hours=2),
                "rainfall_mm": 12.0,
                "source": "open-meteo.com",
                "data_kind": "FORECAST",
                "is_stale": False,
            }],
        }
        self.thresholds = {
            "p90_discharge": 90.0,
            "p95_discharge": 100.0,
            "p99_discharge": 120.0,
            "history_count": 100,
            "history_start": date(2001, 1, 1),
            "history_end": date(2025, 12, 31),
        }

    def test_stale_current_data_returns_insufficient_status_without_forecasts(self):
        stale = {
            **self.current,
            "fetched_at": self.now - timedelta(hours=40),
        }
        service = DischargePredictionService(self.bundle, 36 * 60 * 60)

        result = service.predict(
            "River A",
            {**self.inputs, "current_discharge": stale},
            self.thresholds,
            now=self.now,
        )

        self.assertEqual(result["status"], "insufficient_current_data")
        self.assertGreater(result["data_age_seconds"], 36 * 60 * 60)
        self.assertEqual(result["forecasts"], [])

    def test_missing_current_data_returns_insufficient_status(self):
        service = DischargePredictionService(self.bundle, 36 * 60 * 60)

        result = service.predict(
            "River A",
            {**self.inputs, "current_discharge": None},
            self.thresholds,
            now=self.now,
        )

        self.assertEqual(result["status"], "insufficient_current_data")
        self.assertIsNone(result["data_age_seconds"])
        self.assertEqual(result["forecasts"], [])

    def test_predictions_include_trigger_levels_age_version_and_error_range(self):
        service = DischargePredictionService(self.bundle, 36 * 60 * 60)

        result = service.predict(
            "River A",
            self.inputs,
            self.thresholds,
            now=self.now,
        )

        self.assertEqual(result["status"], "experimental_forecast")
        self.assertEqual(
            result["label"],
            "high-flow trigger, model-based advisory, not a flood warning",
        )
        self.assertEqual(result["model"]["version"], "1.0.0")
        self.assertEqual(result["current_data"]["data_kind"], "SIMULATED_GLOFAS")
        self.assertEqual(len(result["forecasts"]), 7)
        self.assertEqual(
            [row["trigger_level"] for row in result["forecasts"][:3]],
            ["NONE", "TRIGGER_1", "TRIGGER_2"],
        )
        self.assertEqual(
            result["forecasts"][0]["uncertainty"]["historical_mae_m3s"],
            5.0,
        )
        self.assertEqual(result["forecasts"][0]["uncertainty"]["lower_m3s"], 85.0)
        self.assertFalse(
            result["forecasts"][0]["rainfall_forecast_context"]["used_by_model"]
        )
        self.assertIn("not a flood warning", result["source_limitation"])


class PredictionEndpointTests(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.client = TestClient(api.app)

    def test_stale_data_endpoint_returns_insufficient_status(self):
        station_id = "River A"
        now = datetime.now(timezone.utc)
        bundle_fixture = DischargePredictionServiceTests(
            "test_missing_current_data_returns_insufficient_status"
        )
        bundle_fixture.setUp()
        bundle = bundle_fixture.bundle
        store_inputs = {
            "current_discharge": {
                "date": now.date(),
                "discharge": 25.0,
                "source": "open-meteo.com",
                "data_kind": "SIMULATED_GLOFAS",
                "fetched_at": now - timedelta(hours=48),
                "is_stale": False,
            },
            "recent_discharge": [],
            "recent_rainfall": [],
            "rainfall_forecasts": [],
        }
        with (
            patch.object(
                api,
                "get_stations",
                return_value=[{"station": station_id}],
            ),
            patch.object(api, "load_prediction_model", return_value=bundle),
            patch.object(
                api.prediction_store,
                "read_prediction_inputs",
                return_value=store_inputs,
            ),
            patch.object(
                api.prediction_store,
                "read_thresholds",
                return_value=None,
            ),
            patch.object(api.prediction_store, "upsert_thresholds"),
        ):
            response = self.client.post(
                f"/predict/stations/{quote(station_id, safe='')}"
            )

        self.assertEqual(response.status_code, 200)
        self.assertEqual(
            response.json()["status"],
            "insufficient_current_data",
        )
        self.assertEqual(response.json()["forecasts"], [])

    def test_current_data_endpoint_returns_seven_discharge_estimates(self):
        station_id = "River A"
        now = datetime.now(timezone.utc)
        bundle_fixture = DischargePredictionServiceTests(
            "test_missing_current_data_returns_insufficient_status"
        )
        bundle_fixture.setUp()
        inputs = {
            "current_discharge": {
                "date": now.date(),
                "discharge": 25.0,
                "source": "open-meteo.com",
                "data_kind": "SIMULATED_GLOFAS",
                "fetched_at": now - timedelta(minutes=2),
                "is_stale": False,
            },
            "recent_discharge": [],
            "recent_rainfall": [],
            "rainfall_forecasts": [],
        }
        thresholds = {
            "p90_discharge": 90.0,
            "p95_discharge": 100.0,
            "p99_discharge": 120.0,
            "history_count": 100,
            "history_start": date(2001, 1, 1),
            "history_end": date(2025, 12, 31),
        }
        with (
            patch.object(
                api,
                "get_stations",
                return_value=[{"station": station_id}],
            ),
            patch.object(
                api,
                "load_prediction_model",
                return_value=bundle_fixture.bundle,
            ),
            patch.object(
                api.prediction_store,
                "read_prediction_inputs",
                return_value=inputs,
            ),
            patch.object(
                api.prediction_store,
                "read_thresholds",
                return_value=thresholds,
            ),
        ):
            response = self.client.post(
                f"/predict/stations/{quote(station_id, safe='')}"
            )

        self.assertEqual(response.status_code, 200)
        body = response.json()
        self.assertEqual(body["status"], "experimental_forecast")
        self.assertEqual(len(body["forecasts"]), 7)
        self.assertEqual(body["model"]["version"], "1.0.0")


class FakeModel:
    def __init__(self, value):
        self.value = value
        self.last_input = None

    def predict(self, frame):
        self.last_input = frame.copy()
        return np.asarray([self.value])


if __name__ == "__main__":
    unittest.main()
