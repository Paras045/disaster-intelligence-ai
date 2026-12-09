from datetime import datetime, timedelta, timezone
import unittest

from src.triggers import (
    DroughtTriggerConfig,
    FloodTriggerConfig,
    classify_drought,
    classify_flood,
)


FIXED_NOW = datetime(2026, 7, 1, 12, tzinfo=timezone.utc)


def flood_inputs(values, rain_values=None):
    rain_values = rain_values or [0.0, 0.0, 0.0]
    return (
        {
            "discharge_m3s": 10.0,
            "data_age_seconds": 0,
            "is_stale": False,
        },
        [
            {
                "forecast_date": (FIXED_NOW.date() + timedelta(days=index)).isoformat(),
                "discharge_m3s": value,
                "data_age_seconds": 0,
                "is_stale": False,
                "rainfall_forecast": {
                    "rainfall_mm": rain_values[index - 1],
                    "data_age_seconds": 0,
                    "is_stale": False,
                },
            }
            for index, value in enumerate(values, start=1)
        ],
        {
            "p90_discharge": 90.0,
            "p95_discharge": 100.0,
            "p99_discharge": 120.0,
        },
    )


def drought_inputs(**overrides):
    inputs = {
        "spi": 0.0,
        "spi_years": 30,
        "seasonal_rainfall_deficit_pct": 0.0,
        "deficit_years": 10,
        "dry_spell_days": 0,
        "low_flow": False,
        "low_flow_history_years": 10,
        "low_flow_reason_values": [],
        "data_age_seconds": 0,
        "is_stale": False,
    }
    inputs.update(overrides)
    return inputs


class FloodTriggerTests(unittest.TestCase):
    def classify(self, values, rain_values=None):
        return classify_flood(
            *flood_inputs(values, rain_values),
            FloodTriggerConfig(),
            FIXED_NOW,
        )["trigger_level"]

    def test_strict_single_day_boundaries_for_p90_p95_and_p99(self):
        self.assertEqual(self.classify([89.99, 0, 0]), "NONE")
        self.assertEqual(self.classify([90.01, 0, 0]), "TRIGGER_1")
        self.assertEqual(self.classify([99.99, 0, 0]), "TRIGGER_1")
        self.assertEqual(self.classify([100.01, 0, 0]), "TRIGGER_2")
        self.assertEqual(self.classify([119.99, 0, 0]), "TRIGGER_2")
        self.assertEqual(self.classify([120.01, 0, 0]), "TRIGGER_3")

    def test_three_consecutive_p90_days_escalate_to_trigger_two(self):
        self.assertEqual(self.classify([90.01, 90.01, 90.01]), "TRIGGER_2")
        self.assertEqual(self.classify([90.01, 90.01, 90.0]), "TRIGGER_1")

    def test_three_consecutive_p95_days_and_heavy_rain_escalate_to_trigger_three(self):
        self.assertEqual(
            self.classify(
                [100.01, 100.01, 100.01],
                [64.5, 0.0, 0.0],
            ),
            "TRIGGER_3",
        )
        self.assertEqual(
            self.classify(
                [100.01, 100.01, 100.01],
                [64.49, 0.0, 0.0],
            ),
            "TRIGGER_2",
        )

    def test_stale_or_missing_forecast_inputs_are_insufficient(self):
        current, forecasts, thresholds = flood_inputs([0, 0, 0])
        forecasts[1]["rainfall_forecast"]["is_stale"] = True
        result = classify_flood(
            current, forecasts, thresholds, FloodTriggerConfig(), FIXED_NOW
        )
        self.assertEqual(result["trigger_level"], "INSUFFICIENT_DATA")

        forecasts[1]["rainfall_forecast"]["is_stale"] = False
        forecasts.pop()
        result = classify_flood(
            current, forecasts, thresholds, FloodTriggerConfig(), FIXED_NOW
        )
        self.assertEqual(result["trigger_level"], "INSUFFICIENT_DATA")


class DroughtTriggerTests(unittest.TestCase):
    def classify(self, **overrides):
        return classify_drought(
            drought_inputs(**overrides),
            DroughtTriggerConfig(),
            FIXED_NOW,
        )["trigger_level"]

    def test_spi_trigger_boundaries_are_strict(self):
        self.assertEqual(self.classify(spi=-1.0), "NONE")
        self.assertEqual(self.classify(spi=-1.0001), "TRIGGER_1")
        self.assertEqual(
            self.classify(spi=-1.5, dry_spell_days=14),
            "TRIGGER_1",
        )
        self.assertEqual(
            self.classify(spi=-1.5001, dry_spell_days=15),
            "TRIGGER_2",
        )
        self.assertEqual(
            self.classify(
                spi=-2.0,
                dry_spell_days=22,
                low_flow=True,
            ),
            "TRIGGER_2",
        )
        self.assertEqual(
            self.classify(
                spi=-2.0001,
                dry_spell_days=22,
                low_flow=True,
            ),
            "TRIGGER_3",
        )

    def test_deficit_and_dry_spell_trigger_boundaries(self):
        self.assertEqual(
            self.classify(seasonal_rainfall_deficit_pct=25.0),
            "NONE",
        )
        self.assertEqual(
            self.classify(seasonal_rainfall_deficit_pct=25.01),
            "TRIGGER_1",
        )
        self.assertEqual(
            self.classify(
                seasonal_rainfall_deficit_pct=40.0,
                dry_spell_days=15,
            ),
            "TRIGGER_1",
        )
        self.assertEqual(
            self.classify(
                seasonal_rainfall_deficit_pct=40.01,
                dry_spell_days=15,
            ),
            "TRIGGER_2",
        )
        self.assertEqual(
            self.classify(
                seasonal_rainfall_deficit_pct=50.0,
                dry_spell_days=22,
                low_flow=True,
            ),
            "TRIGGER_2",
        )
        self.assertEqual(
            self.classify(
                seasonal_rainfall_deficit_pct=50.01,
                dry_spell_days=22,
                low_flow=True,
            ),
            "TRIGGER_3",
        )

    def test_low_flow_and_dry_spell_must_both_exceed_trigger_three_limits(self):
        self.assertEqual(
            self.classify(
                spi=-2.1,
                dry_spell_days=21,
                low_flow=True,
            ),
            "TRIGGER_2",
        )
        self.assertEqual(
            self.classify(
                spi=-2.1,
                dry_spell_days=22,
                low_flow=False,
            ),
            "TRIGGER_2",
        )

    def test_missing_stale_or_short_baselines_are_insufficient(self):
        for override in (
            {"spi": None},
            {"data_age_seconds": None},
            {"is_stale": True},
            {"spi_years": 29},
            {"deficit_years": 9},
            {"low_flow_history_years": 9},
        ):
            result = classify_drought(
                drought_inputs(**override),
                DroughtTriggerConfig(),
                FIXED_NOW,
            )
            self.assertEqual(result["trigger_level"], "INSUFFICIENT_DATA")


if __name__ == "__main__":
    unittest.main()
