import unittest
from unittest.mock import patch

import numpy as np
import pandas as pd
import xarray as xr

from src.forecasting.features import (
    build_feature_table,
    map_nearest_grid_rainfall,
)
from src.forecasting.registry import register_model
from src.forecasting.training import split_by_target_date, train_and_evaluate


class ForecastFeatureTests(unittest.TestCase):
    def test_features_use_calendar_lags_completed_rain_and_exact_targets(self):
        discharge_dates = pd.date_range("2024-01-01", periods=10, freq="D")
        discharge = pd.DataFrame({
            "station": "River A",
            "date": discharge_dates.delete(3),
            "discharge": [10, 20, 30, 50, 60, 70, 80, 90, 100],
        })
        discharge = pd.concat([
            discharge,
            pd.DataFrame({
                "station": ["River A"],
                "date": [pd.Timestamp("2024-01-05")],
                "discharge": [60],
            }),
        ], ignore_index=True)
        rainfall_dates = pd.date_range("2023-12-29", periods=13, freq="D")
        rainfall = pd.DataFrame({
            "station": "River A",
            "date": rainfall_dates,
            "rainfall_mm": np.arange(1, 14, dtype=float),
        })

        features = build_feature_table(discharge, rainfall)
        row = features.loc[features["date"] == pd.Timestamp("2024-01-05")].iloc[0]

        self.assertEqual(row["discharge_today"], 55)
        self.assertTrue(pd.isna(row["discharge_lag_1d"]))
        self.assertEqual(row["discharge_lag_2d"], 30)
        self.assertEqual(row["discharge_lag_3d"], 20)
        self.assertEqual(row["rainfall_sum_1d"], 7)
        self.assertEqual(row["rainfall_sum_3d"], 18)
        self.assertEqual(row["rainfall_sum_7d"], 28)
        self.assertEqual(row["day_of_year"], 5)
        self.assertEqual(row["target_1d"], 60)
        self.assertEqual(row["target_date_1d"], pd.Timestamp("2024-01-06"))

        missing_day_target = features.loc[
            features["date"] == pd.Timestamp("2024-01-03")
        ].iloc[0]
        self.assertTrue(pd.isna(missing_day_target["target_1d"]))
        self.assertEqual(
            missing_day_target["target_date_1d"],
            pd.Timestamp("2024-01-04"),
        )

    def test_station_rainfall_uses_nearest_grid_cell(self):
        grid = xr.DataArray(
            np.asarray([
                [[1.0, 2.0], [3.0, 4.0]],
                [[5.0, 6.0], [7.0, 8.0]],
            ]),
            coords={
                "TIME": pd.date_range("2024-01-01", periods=2),
                "LATITUDE": [10.0, 11.0],
                "LONGITUDE": [20.0, 21.0],
            },
            dims=("TIME", "LATITUDE", "LONGITUDE"),
        )
        stations = pd.DataFrame({
            "station": ["River A"],
            "latitude": [10.1],
            "longitude": [20.1],
        })

        mapped = map_nearest_grid_rainfall(stations, grid)

        self.assertEqual(mapped["rainfall_mm"].tolist(), [1.0, 5.0])
        self.assertEqual(
            mapped["date"].tolist(),
            list(pd.date_range("2024-01-01", periods=2)),
        )


class ForecastTimeSplitTests(unittest.TestCase):
    def test_train_and_test_targets_are_chronologically_separated(self):
        target_dates = pd.date_range("2020-12-28", periods=8, freq="D")
        features = pd.DataFrame({
            "station": "River A",
            "target_1d": np.arange(1, 9, dtype=float),
            "target_date_1d": target_dates,
        })

        train, test = split_by_target_date(
            features,
            horizon=1,
            test_start=pd.Timestamp("2021-01-01"),
        )

        self.assertLess(
            pd.to_datetime(train["target_date_1d"]).max(),
            pd.to_datetime(test["target_date_1d"]).min(),
        )

    def test_training_evaluation_uses_latest_year_as_holdout(self):
        dates = pd.date_range("2018-01-01", "2022-12-31", freq="D")
        discharge_rows = []
        rainfall_rows = []
        for station_index, station in enumerate(("River A", "River B")):
            flow = np.arange(len(dates), dtype=float) + station_index * 10
            discharge_rows.extend({
                "station": station,
                "date": day,
                "discharge": value,
            } for day, value in zip(dates, flow))
            rainfall_rows.extend({
                "station": station,
                "date": day,
                "rainfall_mm": (
                    float(day.day_of_year % 7)
                    if day.year == 2022
                    else np.nan
                ),
            } for day in dates)
        features = build_feature_table(
            pd.DataFrame(discharge_rows),
            pd.DataFrame(rainfall_rows),
        )

        result = train_and_evaluate(features, test_years=1)

        self.assertEqual(len(result["summary"]), 7)
        for split in result["split_details"].values():
            self.assertLess(split["train_target_end"], split["test_target_start"])
        self.assertTrue(all(
            not any(
                "rainfall" in column
                for column in columns
            )
            for columns in result["feature_columns_by_horizon"].values()
        ))
        self.assertEqual(
            result["test_start"],
            pd.Timestamp("2022-01-01"),
        )
        self.assertIn("mae_hist_gradient_boosting", result["metrics"].columns)
        self.assertIn("nse_persistence", result["metrics"].columns)


class ModelRegistryTests(unittest.TestCase):
    @patch("src.forecasting.registry.psycopg.connect")
    def test_registration_creates_schema_and_upserts_versioned_metrics(
        self,
        connect,
    ):
        connection = connect.return_value.__enter__.return_value
        metadata = {
            "model_name": "river_discharge_hist_gradient_boosting",
            "version": "1.0.0",
            "training_date": "2026-12-07",
            "trained_at": "2026-12-07T12:00:00+00:00",
            "artifact_path": "models/model.joblib",
            "metrics": [{"horizon_days": 1, "mae_macro": 2.5}],
        }

        register_model("postgresql://test", metadata)

        self.assertGreaterEqual(connection.execute.call_count, 2)
        insert_sql = connection.execute.call_args.args[0]
        insert_values = connection.execute.call_args.args[1]
        self.assertIn("INSERT INTO model_registry", insert_sql)
        self.assertIn("ON CONFLICT (model_name, version)", insert_sql)
        self.assertEqual(insert_values[1], "1.0.0")
        self.assertIn('"mae_macro": 2.5', insert_values[5])


if __name__ == "__main__":
    unittest.main()
