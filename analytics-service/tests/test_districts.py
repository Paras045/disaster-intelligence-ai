from datetime import datetime, timezone

import numpy as np
import pandas as pd
import xarray as xr
from shapely.geometry import box

from src import api
from src.districts import aggregate_rainfall_by_district
from src.drought import assess_district_rainfall
from src.triggers import DroughtTriggerConfig


def district(shape_id, geometry):
    return {"shape_id": shape_id, "geometry": geometry}


def rainfall_grid(values, latitudes, longitudes):
    times = pd.date_range("2024-01-01", periods=len(values), freq="D")
    return xr.DataArray(
        np.asarray(values, dtype=float),
        dims=("TIME", "LATITUDE", "LONGITUDE"),
        coords={
            "TIME": times,
            "LATITUDE": latitudes,
            "LONGITUDE": longitudes,
        },
    )


def test_aggregation_uses_only_grid_cell_centres_inside_district():
    grid = rainfall_grid(
        [
            [[1.0, 3.0, 99.0]],
            [[2.0, 4.0, 99.0]],
        ],
        latitudes=[0.5],
        longitudes=[0.5, 1.5, 2.5],
    )

    result = aggregate_rainfall_by_district(
        grid,
        [district("district-a", box(0.0, 0.0, 2.0, 1.0))],
    )["district-a"]

    assert result["cell_count"] == 2
    assert result["daily_rainfall"].tolist() == [2.0, 3.0]


def test_day_is_missing_when_an_inside_cell_is_missing():
    grid = rainfall_grid(
        [
            [[1.0, 3.0]],
            [[2.0, np.nan]],
        ],
        latitudes=[0.5],
        longitudes=[0.5, 1.5],
    )

    result = aggregate_rainfall_by_district(
        grid,
        [district("district-a", box(0.0, 0.0, 2.0, 1.0))],
    )["district-a"]

    assert result["cell_count"] == 2
    assert result["daily_rainfall"].iloc[0] == 2.0
    assert np.isnan(result["daily_rainfall"].iloc[1])


def test_district_with_no_cells_has_empty_series_and_insufficient_data():
    grid = rainfall_grid([[[1.0]]], latitudes=[0.5], longitudes=[0.5])
    district_result = aggregate_rainfall_by_district(
        grid,
        [district("district-empty", box(10.0, 10.0, 11.0, 11.0))],
    )["district-empty"]

    assessment = assess_district_rainfall(
        district_result["daily_rainfall"],
        district_result["cell_count"],
        DroughtTriggerConfig(),
        datetime(2024, 1, 2, tzinfo=timezone.utc),
    )

    assert district_result["cell_count"] == 0
    assert district_result["daily_rainfall"].empty
    assert assessment["trigger_level"] == "INSUFFICIENT_DATA"
    assert "spi_baseline_years" in assessment["missing_inputs"]
    assert "seasonal_deficit_baseline_years" in assessment["missing_inputs"]


def test_short_rainfall_history_reports_years_and_insufficient_data():
    index = pd.date_range("2024-01-01", "2024-12-30", freq="D")
    daily_rainfall = pd.Series(2.0, index=index)

    assessment = assess_district_rainfall(
        daily_rainfall,
        cell_count=2,
        config=DroughtTriggerConfig(),
        now=datetime(2024, 12, 31, tzinfo=timezone.utc),
    )

    assert assessment["trigger_level"] == "INSUFFICIENT_DATA"
    assert assessment["spi_years"] < 30
    assert assessment["deficit_years"] < 10
    assert "spi_baseline_years" in assessment["missing_inputs"]
    assert "seasonal_deficit_baseline_years" in assessment["missing_inputs"]


def test_district_geojson_endpoint_includes_stable_and_display_names(monkeypatch):
    monkeypatch.setattr(
        api,
        "load_districts",
        lambda: [
            {
                "shape_id": "shape-a",
                "source_name_2021": "Aurangabad",
                "display_name": "Chhatrapati Sambhajinagar",
                "properties": {"shapeID": "shape-a", "shapeName": "Aurangabad"},
                "geometry": box(0.0, 0.0, 1.0, 1.0),
            }
        ],
    )

    result = api.get_district_boundaries()

    assert result["type"] == "FeatureCollection"
    assert len(result["features"]) == 1
    feature = result["features"][0]
    assert feature["id"] == "shape-a"
    assert feature["properties"]["shape_id"] == "shape-a"
    assert feature["properties"]["display_label"] == (
        "Chhatrapati Sambhajinagar (Aurangabad)"
    )
