import logging
from pathlib import Path

import numpy as np
import pandas as pd
import xarray as xr

LOGGER = logging.getLogger(__name__)

DISCHARGE_FEATURES = (
    "discharge_today",
    "discharge_lag_1d",
    "discharge_lag_2d",
    "discharge_lag_3d",
    "discharge_lag_7d",
    "rainfall_sum_1d",
    "rainfall_sum_3d",
    "rainfall_sum_7d",
    "day_of_year",
)
HORIZONS = tuple(range(1, 8))


def load_discharge_data(path: Path) -> tuple[pd.DataFrame, pd.DataFrame]:
    raw = pd.read_csv(path)
    required = {
        "Station",
        "Data Acquisition Time",
        "Manual Daily River Water Discharge (m3/sec)",
        "Latitude",
        "Longitude",
    }
    missing = required - set(raw.columns)
    if missing:
        raise ValueError(f"Discharge data is missing columns: {sorted(missing)}")

    raw["station"] = raw["Station"].astype("string").str.strip()
    raw["observed_at"] = pd.to_datetime(
        raw["Data Acquisition Time"],
        format="%d-%m-%Y %H:%M",
        errors="coerce",
    )
    raw["discharge"] = pd.to_numeric(
        raw["Manual Daily River Water Discharge (m3/sec)"],
        errors="coerce",
    )
    raw["latitude"] = pd.to_numeric(raw["Latitude"], errors="coerce")
    raw["longitude"] = pd.to_numeric(raw["Longitude"], errors="coerce")

    invalid_measurements = raw[["station", "observed_at", "discharge"]].isna().any(axis=1)
    if invalid_measurements.any():
        LOGGER.warning(
            "Skipping %s discharge rows with invalid station, date, or value",
            int(invalid_measurements.sum()),
        )
    valid = raw.loc[~invalid_measurements].copy()
    valid["date"] = valid["observed_at"].dt.normalize()
    if valid.empty:
        raise ValueError("Discharge dataset has no valid observations")

    coordinate_rows = valid.dropna(subset=["latitude", "longitude"])
    coordinates = (
        coordinate_rows.sort_values("observed_at")
        .drop_duplicates("station", keep="last")
        [["station", "latitude", "longitude"]]
        .reset_index(drop=True)
    )
    missing_coordinates = set(valid["station"]) - set(coordinates["station"])
    if missing_coordinates:
        LOGGER.warning(
            "%s station(s) have no usable coordinates for rainfall mapping",
            len(missing_coordinates),
        )

    duplicate_days = int(valid.duplicated(["station", "date"]).sum())
    if duplicate_days:
        LOGGER.info(
            "Aggregating %s duplicate station-day discharge rows by median",
            duplicate_days,
        )
    daily = (
        valid.groupby(["station", "date"], as_index=False, sort=True)
        .agg(discharge=("discharge", "median"))
    )
    return daily, coordinates


def load_rainfall_grid(path: Path) -> xr.DataArray:
    with xr.open_dataset(path) as dataset:
        if "RAINFALL" not in dataset:
            raise ValueError("Rainfall dataset has no RAINFALL variable")
        rainfall = dataset["RAINFALL"]
        required_dimensions = {"TIME", "LATITUDE", "LONGITUDE"}
        missing = required_dimensions - set(rainfall.dims)
        if missing:
            raise ValueError(
                f"Rainfall data is missing dimensions: {sorted(missing)}"
            )
        return rainfall.transpose("TIME", "LATITUDE", "LONGITUDE").load()


def map_nearest_grid_rainfall(
    stations: pd.DataFrame,
    rainfall: xr.DataArray,
) -> pd.DataFrame:
    required_station_columns = {"station", "latitude", "longitude"}
    missing = required_station_columns - set(stations.columns)
    if missing:
        raise ValueError(
            f"Station coordinates are missing columns: {sorted(missing)}"
        )
    required_dimensions = {"TIME", "LATITUDE", "LONGITUDE"}
    if not required_dimensions.issubset(rainfall.dims):
        raise ValueError("Rainfall data must have TIME, LATITUDE, LONGITUDE")

    latitudes = np.asarray(rainfall["LATITUDE"].values, dtype=float)
    longitudes = np.asarray(rainfall["LONGITUDE"].values, dtype=float)
    if (
        latitudes.size == 0
        or longitudes.size == 0
        or not np.isfinite(latitudes).all()
        or not np.isfinite(longitudes).all()
    ):
        raise ValueError("Rainfall grid coordinates must be finite and non-empty")

    times = pd.DatetimeIndex(pd.to_datetime(rainfall["TIME"].values)).normalize()
    if times.has_duplicates:
        raise ValueError("Rainfall grid has duplicate dates")

    rows = []
    grid_latitudes = np.deg2rad(latitudes)[:, np.newaxis]
    grid_longitudes = np.deg2rad(longitudes)[np.newaxis, :]
    for station in stations.drop_duplicates("station").itertuples(index=False):
        latitude = float(station.latitude)
        longitude = float(station.longitude)
        if not np.isfinite(latitude) or not np.isfinite(longitude):
            raise ValueError(f"Station {station.station!r} has invalid coordinates")
        if not -90 <= latitude <= 90 or not -180 <= longitude <= 180:
            raise ValueError(f"Station {station.station!r} has out-of-range coordinates")

        station_latitude = np.deg2rad(latitude)
        station_longitude = np.deg2rad(longitude)
        delta_latitude = grid_latitudes - station_latitude
        delta_longitude = grid_longitudes - station_longitude
        haversine = (
            np.sin(delta_latitude / 2) ** 2
            + np.cos(station_latitude)
            * np.cos(grid_latitudes)
            * np.sin(delta_longitude / 2) ** 2
        )
        distance = 2 * np.arcsin(np.sqrt(np.clip(haversine, 0, 1)))
        latitude_index, longitude_index = np.unravel_index(
            int(np.argmin(distance)),
            distance.shape,
        )
        values = rainfall.isel(
            LATITUDE=latitude_index,
            LONGITUDE=longitude_index,
        ).values
        rows.extend(
            {
                "station": station.station,
                "date": date,
                "rainfall_mm": value,
            }
            for date, value in zip(times, values)
        )

    return pd.DataFrame(rows, columns=["station", "date", "rainfall_mm"])


def build_feature_table(
    daily_discharge: pd.DataFrame,
    daily_rainfall: pd.DataFrame,
) -> pd.DataFrame:
    required_discharge = {"station", "date", "discharge"}
    missing = required_discharge - set(daily_discharge.columns)
    if missing:
        raise ValueError(
            f"Discharge data is missing columns: {sorted(missing)}"
        )
    required_rainfall = {"station", "date", "rainfall_mm"}
    missing = required_rainfall - set(daily_rainfall.columns)
    if missing:
        raise ValueError(f"Rainfall data is missing columns: {sorted(missing)}")

    discharge = daily_discharge[["station", "date", "discharge"]].copy()
    discharge["station"] = discharge["station"].astype("string").str.strip()
    discharge["date"] = pd.to_datetime(discharge["date"], errors="raise").dt.normalize()
    discharge["discharge"] = pd.to_numeric(discharge["discharge"], errors="coerce")
    discharge = discharge.dropna(subset=["station", "date", "discharge"])
    discharge = (
        discharge.groupby(["station", "date"], as_index=False, sort=True)
        .agg(discharge=("discharge", "median"))
    )
    if discharge.empty:
        raise ValueError("No valid daily discharge observations were provided")

    rainfall = daily_rainfall[["station", "date", "rainfall_mm"]].copy()
    rainfall["station"] = rainfall["station"].astype("string").str.strip()
    rainfall["date"] = pd.to_datetime(rainfall["date"], errors="raise").dt.normalize()
    rainfall["rainfall_mm"] = pd.to_numeric(
        rainfall["rainfall_mm"],
        errors="coerce",
    )
    if rainfall.duplicated(["station", "date"]).any():
        raise ValueError("Rainfall data must have at most one value per station-day")

    rainfall_groups = {
        station: group.set_index("date")["rainfall_mm"]
        for station, group in rainfall.groupby("station", sort=False)
    }
    feature_rows = []
    for station, station_discharge in discharge.groupby("station", sort=True):
        series = station_discharge.set_index("date")["discharge"].sort_index()
        calendar = pd.date_range(series.index.min(), series.index.max(), freq="D")
        history_calendar = pd.date_range(
            calendar[0] - pd.Timedelta(days=7),
            calendar[-1],
            freq="D",
        )
        daily_flow = series.reindex(history_calendar)
        rain_series = rainfall_groups.get(station)
        if rain_series is None:
            daily_rain = pd.Series(np.nan, index=history_calendar, dtype=float)
        else:
            daily_rain = rain_series.reindex(history_calendar).astype(float)

        features = pd.DataFrame({
            "station": station,
            "date": calendar,
            "discharge_today": daily_flow.reindex(calendar).to_numpy(),
            "day_of_year": calendar.day_of_year,
        })
        for lag in (1, 2, 3, 7):
            features[f"discharge_lag_{lag}d"] = (
                daily_flow.shift(lag).reindex(calendar).to_numpy()
            )

        completed_rain = daily_rain.shift(1)
        for window in (1, 3, 7):
            features[f"rainfall_sum_{window}d"] = (
                completed_rain
                .rolling(window=window, min_periods=window)
                .sum()
                .reindex(calendar)
                .to_numpy()
            )

        for horizon in HORIZONS:
            features[f"target_{horizon}d"] = (
                daily_flow.shift(-horizon).reindex(calendar).to_numpy()
            )
            features[f"target_date_{horizon}d"] = (
                calendar + pd.to_timedelta(horizon, unit="D")
            )

        feature_rows.append(features.loc[features["discharge_today"].notna()])

    return pd.concat(feature_rows, ignore_index=True)
