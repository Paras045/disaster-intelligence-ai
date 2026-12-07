
import logging
import os
from contextlib import asynccontextmanager
from datetime import date, datetime, time, timezone
from functools import lru_cache
from pathlib import Path

import joblib
import pandas as pd
import xarray as xr
from fastapi import FastAPI, HTTPException, Query
from fastapi.middleware.cors import CORSMiddleware

from src.forecasting.errors import PredictionStoreUnavailable
from src.forecasting.features import load_discharge_data
from src.forecasting.prediction import (
    DischargePredictionService,
    compute_station_thresholds,
)
from src.forecasting.prediction_store import PostgresPredictionStore
from src.live_feed.errors import LiveStoreUnavailable
from src.live_feed.job import LiveFeedJob
from src.live_feed.models import StationLocation
from src.live_feed.open_meteo import OpenMeteoAdapter
from src.live_feed.scheduler import LiveFeedScheduler
from src.live_feed.store import PostgresLiveStore

LOGGER = logging.getLogger(__name__)

# Project paths
PROJECT_ROOT = Path(__file__).resolve().parents[2]
DATA_FILE = PROJECT_ROOT / "datasets" / "raw" / "maharashtra_river_discharge.csv"
RAINFALL_FILE = (
    PROJECT_ROOT
    / "datasets"
    / "raw"
    / "RFone_imd_rf_1x1_2024.nc"
)

# Preliminary rectangular region, not an exact state boundary.
RAINFALL_LAT_MIN = 15.5
RAINFALL_LAT_MAX = 22.5
RAINFALL_LON_MIN = 72.5
RAINFALL_LON_MAX = 80.5

STATION_COL = "Station"
DISTRICT_COL = "District"
RIVER_COL = "River"
LAT_COL = "Latitude"
LON_COL = "Longitude"
TIME_COL = "Data Acquisition Time"
DISCHARGE_COL = "Manual Daily River Water Discharge (m3/sec)"


def _environment_integer(name: str, default: int) -> int:
    try:
        return int(os.getenv(name, str(default)))
    except ValueError as error:
        raise ValueError(f"{name} must be an integer") from error


DATABASE_URL = os.getenv(
    "DATABASE_URL",
    "postgresql://disaster:localdev@database:5432/disaster_intelligence",
)
LIVE_SOURCE = "open-meteo.com"
LIVE_DATA_STALE_AFTER_SECONDS = _environment_integer(
    "LIVE_DATA_STALE_AFTER_SECONDS",
    36 * 60 * 60,
)
LIVE_FORECAST_STALE_AFTER_SECONDS = _environment_integer(
    "LIVE_FORECAST_STALE_AFTER_SECONDS",
    36 * 60 * 60,
)
live_store = PostgresLiveStore(DATABASE_URL)
prediction_store = PostgresPredictionStore(DATABASE_URL)
FORECAST_MODEL_FILE = (
    Path(__file__).resolve().parents[1]
    / "models"
    / "river_discharge_hist_gradient_boosting_v1.0.0.joblib"
)
PREDICTION_MAX_DATA_AGE_SECONDS = _environment_integer(
    "PREDICTION_MAX_DATA_AGE_SECONDS",
    36 * 60 * 60,
)
THRESHOLD_SOURCE = "maharashtra_river_discharge.csv"


@lru_cache(maxsize=1)
def load_prediction_model():
    if not FORECAST_MODEL_FILE.exists():
        raise FileNotFoundError(
            f"Forecast model not found: {FORECAST_MODEL_FILE}"
        )
    bundle = joblib.load(FORECAST_MODEL_FILE)
    if not isinstance(bundle, dict) or not {
        "metadata",
        "models",
    }.issubset(bundle):
        raise ValueError("Forecast model artifact has an invalid structure")
    return bundle


@lru_cache(maxsize=1)
def historical_discharge_thresholds():
    daily, _coordinates = load_discharge_data(DATA_FILE)
    return compute_station_thresholds(daily)


def _live_station_locations() -> list[StationLocation]:
    stations = []
    for row in get_stations():
        station_id = row["station"]
        if not station_id:
            LOGGER.warning("Skipping a historical station with no station ID")
            continue
        stations.append(StationLocation(
            station_id=str(station_id),
            latitude=row["latitude"],
            longitude=row["longitude"],
        ))
    return stations


@asynccontextmanager
async def lifespan(_app):
    scheduler = None
    adapter = None
    if os.getenv("LIVE_FEED_SCHEDULER_ENABLED", "true").casefold() == "true":
        interval_hours = _environment_integer("LIVE_FEED_INTERVAL_HOURS", 12)
        if interval_hours not in (12, 24):
            raise ValueError("LIVE_FEED_INTERVAL_HOURS must be 12 or 24")
        adapter = OpenMeteoAdapter(
            timeout_seconds=float(os.getenv("LIVE_FEED_TIMEOUT_SECONDS", "10")),
            max_attempts=_environment_integer("LIVE_FEED_MAX_ATTEMPTS", 3),
            backoff_seconds=float(
                os.getenv("LIVE_FEED_BACKOFF_SECONDS", "1")
            ),
        )
        job = LiveFeedJob(
            adapter,
            live_store,
            batch_size=_environment_integer("LIVE_FEED_BATCH_SIZE", 20),
        )
        scheduler = LiveFeedScheduler(
            job,
            _live_station_locations,
            interval_seconds=interval_hours * 60 * 60,
            initial_delay_seconds=_environment_integer(
                "LIVE_FEED_INITIAL_DELAY_SECONDS",
                30,
            ),
        )
        scheduler.start()
    try:
        yield
    finally:
        if scheduler is not None:
            scheduler.stop()
        if adapter is not None:
            adapter.close()


app = FastAPI(
    title="Disaster Intelligence AI API",
    description="River discharge monitoring API for Maharashtra",
    version="0.1.0",
    lifespan=lifespan,
)

app.add_middleware(
    CORSMiddleware,
    allow_origins=["http://localhost:5173"],
    allow_credentials=True,
    allow_methods=["*"],
    allow_headers=["*"],
)


@lru_cache(maxsize=1)
def load_river_data():
    if not DATA_FILE.exists():
        raise FileNotFoundError(f"Dataset not found: {DATA_FILE}")

    df = pd.read_csv(DATA_FILE)

    required_columns = [
        STATION_COL,
        DISTRICT_COL,
        RIVER_COL,
        LAT_COL,
        LON_COL,
        TIME_COL,
        DISCHARGE_COL,
    ]

    missing = [col for col in required_columns if col not in df.columns]
    if missing:
        raise ValueError(f"Missing CSV columns: {missing}")

    df[STATION_COL] = df[STATION_COL].astype("string").str.strip()
    df[DISTRICT_COL] = df[DISTRICT_COL].astype("string").str.strip()
    df[RIVER_COL] = df[RIVER_COL].astype("string").str.strip()

    df[TIME_COL] = pd.to_datetime(
        df[TIME_COL],
        format="%d-%m-%Y %H:%M",
        errors="coerce",
    )

    df[DISCHARGE_COL] = pd.to_numeric(
        df[DISCHARGE_COL],
        errors="coerce",
    )

    df[LAT_COL] = pd.to_numeric(df[LAT_COL], errors="coerce")
    df[LON_COL] = pd.to_numeric(df[LON_COL], errors="coerce")

    return df


@lru_cache(maxsize=1)
def load_rainfall_data():
    if not RAINFALL_FILE.exists():
        raise FileNotFoundError(
            f"Rainfall dataset not found: {RAINFALL_FILE}"
        )

    dataset = xr.open_dataset(RAINFALL_FILE)
    if "RAINFALL" not in dataset:
        raise ValueError("RAINFALL variable not found in NetCDF dataset")

    rainfall = dataset["RAINFALL"]
    required_coords = ["TIME", "LATITUDE", "LONGITUDE"]
    missing_coords = [
        coord for coord in required_coords if coord not in rainfall.coords
    ]
    if missing_coords:
        raise ValueError(
            f"Missing rainfall coordinates: {missing_coords}"
        )

    return rainfall.sel(
        LATITUDE=slice(RAINFALL_LAT_MIN, RAINFALL_LAT_MAX),
        LONGITUDE=slice(RAINFALL_LON_MIN, RAINFALL_LON_MAX),
    )


@app.get("/")
def root():
    return {
        "project": "Disaster Intelligence AI",
        "status": "running",
        "docs": "/docs",
    }


@app.get("/api/summary")
def get_summary():
    df = load_river_data()

    valid_dates = df[TIME_COL].dropna()

    return {
        "total_records": int(len(df)),
        "total_stations": int(df[STATION_COL].nunique()),
        "total_districts": int(df[DISTRICT_COL].nunique()),
        "total_rivers": int(df[RIVER_COL].nunique()),
        "latest_observation": (
            valid_dates.max().isoformat() if not valid_dates.empty else None
        ),
        "data_source": "Maharashtra river discharge CSV",
        "data_type": "Historical observations, not live measurements",
    }


@app.get("/api/stations")
def get_stations():
    df = load_river_data()

    valid = df.dropna(subset=[STATION_COL, TIME_COL]).copy()

    if valid.empty:
        return []

    # Keep the latest observation for each station and district.
    latest_indices = valid.groupby(
        [STATION_COL, DISTRICT_COL],
        dropna=False,
    )[TIME_COL].idxmax()

    latest = valid.loc[latest_indices].copy()

    counts = (
        valid.groupby([STATION_COL, DISTRICT_COL], dropna=False)
        .size()
        .reset_index(name="record_count")
    )

    latest = latest.merge(
        counts,
        on=[STATION_COL, DISTRICT_COL],
        how="left",
    )

    latest = latest.sort_values(STATION_COL)

    result = []

    for _, row in latest.iterrows():
        result.append({
            "station": row[STATION_COL],
            "district": row[DISTRICT_COL],
            "river": row[RIVER_COL],
            "latitude": (
                float(row[LAT_COL]) if pd.notna(row[LAT_COL]) else None
            ),
            "longitude": (
                float(row[LON_COL]) if pd.notna(row[LON_COL]) else None
            ),
            "latest_discharge": (
                float(row[DISCHARGE_COL])
                if pd.notna(row[DISCHARGE_COL]) else None
            ),
            "latest_observation": row[TIME_COL].isoformat(),
            "record_count": int(row["record_count"]),
        })

    return result


@app.get("/live/stations/{station_id}")
def get_live_station(station_id: str):
    station = next(
        (
            item
            for item in get_stations()
            if item["station"] == station_id.strip()
        ),
        None,
    )
    if station is None:
        raise HTTPException(status_code=404, detail="Station not found")
    try:
        live_data = live_store.read_station(station_id.strip(), LIVE_SOURCE)
    except LiveStoreUnavailable as error:
        LOGGER.exception("Live station data store is unavailable")
        raise HTTPException(
            status_code=503,
            detail="Live station data is temporarily unavailable",
        ) from error

    now = datetime.now(timezone.utc)
    rainfall = _serialize_daily_value(
        live_data["latest_rainfall"],
        "rainfall_mm",
        now,
        LIVE_DATA_STALE_AFTER_SECONDS,
    )
    available_rainfall = _serialize_daily_value(
        live_data["available_rainfall"],
        "rainfall_mm",
        now,
        LIVE_DATA_STALE_AFTER_SECONDS,
    )
    discharge = _serialize_daily_value(
        live_data["latest_discharge"],
        "discharge",
        now,
        LIVE_DATA_STALE_AFTER_SECONDS,
    )
    available_discharge = _serialize_daily_value(
        live_data["available_discharge"],
        "discharge",
        now,
        LIVE_DATA_STALE_AFTER_SECONDS,
    )
    forecasts = [
        _serialize_forecast(value, now)
        for value in live_data["forecast"]
    ]

    return {
        "station_id": station_id.strip(),
        "district": station["district"],
        "river": station["river"],
        "latitude": station["latitude"],
        "longitude": station["longitude"],
        "model_reanalysis_rainfall": rainfall,
        "latest_available_model_reanalysis_rainfall": available_rainfall,
        "simulated_discharge": discharge,
        "latest_available_simulated_discharge": available_discharge,
        "rainfall_forecast": forecasts,
        "data_age_seconds": {
            "model_reanalysis_rainfall": (
                rainfall["data_age_seconds"] if rainfall else None
            ),
            "simulated_discharge": (
                discharge["data_age_seconds"] if discharge else None
            ),
            "rainfall_forecast": (
                forecasts[0]["data_age_seconds"] if forecasts else None
            ),
        },
        "is_stale": {
            "model_reanalysis_rainfall": (
                rainfall["is_stale"] if rainfall else True
            ),
            "simulated_discharge": (
                discharge["is_stale"] if discharge else True
            ),
            "rainfall_forecast": (
                not forecasts or any(item["is_stale"] for item in forecasts)
            ),
        },
        "historical_source_note": (
            "Phase 1 historical datasets and live Open-Meteo values have "
            "different sources and may have different bias."
        ),
    }


@app.post("/predict/stations/{station_id}")
def predict_station_discharge(station_id: str):
    normalized_station_id = station_id.strip()
    station_exists = any(
        item["station"] == normalized_station_id
        for item in get_stations()
    )
    if not station_exists:
        raise HTTPException(status_code=404, detail="Station not found")

    try:
        model_bundle = load_prediction_model()
    except FileNotFoundError as error:
        LOGGER.exception("Forecast model artifact is missing")
        raise HTTPException(
            status_code=503,
            detail="Discharge forecast model is not installed",
        ) from error

    now = datetime.now(timezone.utc)
    try:
        inputs = prediction_store.read_prediction_inputs(
            normalized_station_id,
            now.date(),
        )
        thresholds = prediction_store.read_thresholds(
            normalized_station_id,
            THRESHOLD_SOURCE,
        )
        if thresholds is None:
            calculated = historical_discharge_thresholds()
            prediction_store.upsert_thresholds(
                calculated,
                THRESHOLD_SOURCE,
            )
            thresholds = next(
                (
                    row
                    for row in calculated
                    if row["station_id"] == normalized_station_id
                ),
                None,
            )
    except PredictionStoreUnavailable as error:
        LOGGER.exception("Prediction input store is unavailable")
        raise HTTPException(
            status_code=503,
            detail="Current station data is temporarily unavailable",
        ) from error

    service = DischargePredictionService(
        model_bundle,
        maximum_data_age_seconds=PREDICTION_MAX_DATA_AGE_SECONDS,
    )
    try:
        return service.predict(
            normalized_station_id,
            inputs,
            thresholds,
            now=now,
        )
    except ValueError as error:
        LOGGER.exception("Could not build station discharge forecast")
        raise HTTPException(
            status_code=503,
            detail="Station discharge forecast could not be generated",
        ) from error


def _serialize_daily_value(
    record: dict | None,
    value_key: str,
    now: datetime,
    stale_after_seconds: int,
) -> dict | None:
    if record is None:
        return None
    record_date = record["date"]
    value_time = (
        datetime.combine(record_date, time.min, tzinfo=timezone.utc)
        if isinstance(record_date, date) and not isinstance(record_date, datetime)
        else _as_utc_datetime(record_date)
    )
    age_seconds = max(0, int((now - value_time).total_seconds()))
    value = record[value_key]
    return {
        "date": record_date.isoformat(),
        value_key: value,
        "source": record["source"],
        "data_kind": record["data_kind"],
        "fetched_at": _as_utc_datetime(record["fetched_at"]).isoformat(),
        "data_age_seconds": age_seconds,
        "is_stale": (
            record["is_stale"]
            or value is None
            or age_seconds > stale_after_seconds
        ),
    }


def _serialize_forecast(record: dict, now: datetime) -> dict:
    issued_at = _as_utc_datetime(record["issued_at"])
    age_seconds = max(0, int((now - issued_at).total_seconds()))
    return {
        "forecast_date": record["forecast_date"].isoformat(),
        "issued_at": issued_at.isoformat(),
        "rainfall_mm": record["rainfall_mm"],
        "source": record["source"],
        "data_kind": record["data_kind"],
        "data_age_seconds": age_seconds,
        "is_stale": (
            record["is_stale"]
            or record["rainfall_mm"] is None
            or age_seconds > LIVE_FORECAST_STALE_AFTER_SECONDS
        ),
    }


def _as_utc_datetime(value: datetime) -> datetime:
    if value.tzinfo is None:
        return value.replace(tzinfo=timezone.utc)
    return value.astimezone(timezone.utc)


@app.get("/api/discharge/recent")
def get_recent_discharge(
    limit: int = Query(default=20, ge=1, le=100)
):
    df = load_river_data()

    recent = (
        df.dropna(subset=[TIME_COL])
        .sort_values(TIME_COL, ascending=False)
        .head(limit)
    )

    return [
        {
            "station": row[STATION_COL],
            "district": row[DISTRICT_COL],
            "river": row[RIVER_COL],
            "discharge": (
                float(row[DISCHARGE_COL])
                if pd.notna(row[DISCHARGE_COL]) else None
            ),
            "observation_time": row[TIME_COL].isoformat(),
        }
        for _, row in recent.iterrows()
    ]


@app.get("/api/stations/{station_name}")
def get_station_history(station_name: str):
    df = load_river_data()

    station_data = df[
        df[STATION_COL].str.casefold() == station_name.strip().casefold()
    ].dropna(subset=[TIME_COL])

    if station_data.empty:
        raise HTTPException(status_code=404, detail="Station not found")

    station_data = station_data.sort_values(TIME_COL)

    return [
        {
            "observation_time": row[TIME_COL].isoformat(),
            "discharge": (
                float(row[DISCHARGE_COL])
                if pd.notna(row[DISCHARGE_COL]) else None
            ),
        }
        for _, row in station_data.iterrows()
    ]


@app.get("/api/rainfall/summary")
def get_rainfall_summary():
    rainfall = load_rainfall_data()

    valid_count = int(rainfall.count().item())
    total_count = int(rainfall.size)
    missing_count = total_count - valid_count
    minimum = rainfall.min(skipna=True).item()
    maximum = rainfall.max(skipna=True).item()
    average = rainfall.mean(skipna=True).item()

    return {
        "data_source": "IMD RFone rainfall dataset",
        "data_type": "Historical daily rainfall observations",
        "year": 2024,
        "unit": rainfall.attrs.get("units", "mm"),
        "grid_dimensions": {
            "days": int(rainfall.sizes["TIME"]),
            "latitude_points": int(rainfall.sizes["LATITUDE"]),
            "longitude_points": int(rainfall.sizes["LONGITUDE"]),
        },
        "geographic_selection": {
            "latitude_min": RAINFALL_LAT_MIN,
            "latitude_max": RAINFALL_LAT_MAX,
            "longitude_min": RAINFALL_LON_MIN,
            "longitude_max": RAINFALL_LON_MAX,
            "description": (
                "Preliminary rectangular Maharashtra-region selection"
            ),
        },
        "valid_observations": valid_count,
        "missing_observations": missing_count,
        "missing_percentage": (
            round((missing_count / total_count) * 100, 2)
            if total_count
            else 0
        ),
        "minimum_rainfall_mm": (
            float(minimum) if pd.notna(minimum) else None
        ),
        "maximum_rainfall_mm": (
            float(maximum) if pd.notna(maximum) else None
        ),
        "average_rainfall_mm": (
            round(float(average), 4) if pd.notna(average) else None
        ),
    }


@app.get("/api/rainfall/daily")
def get_daily_rainfall():
    rainfall = load_rainfall_data()
    daily_average = rainfall.mean(
        dim=["LATITUDE", "LONGITUDE"],
        skipna=True,
    )
    daily_maximum = rainfall.max(
        dim=["LATITUDE", "LONGITUDE"],
        skipna=True,
    )
    daily_valid = rainfall.count(dim=["LATITUDE", "LONGITUDE"])
    total_grid_cells = (
        rainfall.sizes["LATITUDE"] * rainfall.sizes["LONGITUDE"]
    )

    result = []
    for timestamp in rainfall.TIME.values:
        average = daily_average.sel(TIME=timestamp).item()
        maximum = daily_maximum.sel(TIME=timestamp).item()
        valid = int(daily_valid.sel(TIME=timestamp).item())
        missing = total_grid_cells - valid

        result.append({
            "date": pd.Timestamp(timestamp).strftime("%Y-%m-%d"),
            "average_rainfall_mm": (
                round(float(average), 3) if pd.notna(average) else None
            ),
            "maximum_rainfall_mm": (
                round(float(maximum), 3) if pd.notna(maximum) else None
            ),
            "valid_grid_cells": valid,
            "missing_grid_cells": missing,
            "missing_percentage": (
                round((missing / total_grid_cells) * 100, 2)
                if total_grid_cells
                else 0
            ),
        })

    return result


@app.get("/api/rainfall/monthly")
def get_monthly_rainfall():
    rainfall = load_rainfall_data()
    daily_average = rainfall.mean(
        dim=["LATITUDE", "LONGITUDE"],
        skipna=True,
    )
    monthly_average = daily_average.resample(TIME="MS").mean(skipna=True)
    monthly_peak = daily_average.resample(TIME="MS").max(skipna=True)

    result = []
    for timestamp in monthly_average.TIME.values:
        average = monthly_average.sel(TIME=timestamp).item()
        peak = monthly_peak.sel(TIME=timestamp).item()
        result.append({
            "month": pd.Timestamp(timestamp).strftime("%Y-%m"),
            "average_daily_rainfall_mm": (
                round(float(average), 3) if pd.notna(average) else None
            ),
            "peak_daily_average_rainfall_mm": (
                round(float(peak), 3) if pd.notna(peak) else None
            ),
        })

    return result
