from datetime import date, datetime, time, timezone
from typing import Mapping, Sequence

import numpy as np
import pandas as pd

from .features import DISCHARGE_FEATURES, HORIZONS
from ..triggers import FLOOD_LABEL, FloodTriggerConfig, TRIGGER_PRESENTATION

TRIGGER_LABEL = FLOOD_LABEL
SOURCE_LIMITATION = (
    "Current discharge is simulated GloFAS output; the model was trained on "
    "historical manual discharge records. Treat these experimental forecasts "
    "as indicative only. This is not a flood warning."
)


def compute_station_thresholds(
    daily_history: pd.DataFrame,
    config: FloodTriggerConfig | None = None,
) -> list[dict[str, object]]:
    trigger_config = config or FloodTriggerConfig.from_env()
    required = {"station", "date", "discharge"}
    missing = required - set(daily_history.columns)
    if missing:
        raise ValueError(f"History is missing columns: {sorted(missing)}")

    history = daily_history[list(required)].copy()
    history["station"] = history["station"].astype("string").str.strip()
    history["date"] = pd.to_datetime(history["date"], errors="coerce")
    history["discharge"] = pd.to_numeric(history["discharge"], errors="coerce")
    history = history.dropna(subset=["station", "date", "discharge"])
    if history.empty:
        raise ValueError("No valid discharge history is available")

    history["date"] = history["date"].dt.normalize()
    daily = (
        history.groupby(["station", "date"], as_index=False)
        .agg(discharge=("discharge", "median"))
    )
    thresholds = []
    for station, group in daily.groupby("station", sort=True):
        values = group["discharge"].to_numpy(dtype=float)
        thresholds.append({
            "station_id": str(station),
            "p90_discharge": float(np.quantile(values, trigger_config.p90_quantile)),
            "p95_discharge": float(np.quantile(values, trigger_config.p95_quantile)),
            "p99_discharge": float(np.quantile(values, trigger_config.p99_quantile)),
            "history_count": int(values.size),
            "history_start": group["date"].min().date(),
            "history_end": group["date"].max().date(),
        })
    return thresholds


def classify_daily_flow(
    discharge: float,
    p90_discharge: float,
    p95_discharge: float,
    p99_discharge: float,
    rainfall_mm_24h: float | None,
    config: FloodTriggerConfig,
) -> str:
    if not np.isfinite(
        [discharge, p90_discharge, p95_discharge, p99_discharge]
    ).all():
        raise ValueError("Discharge and thresholds must be finite")
    if not p90_discharge <= p95_discharge <= p99_discharge:
        raise ValueError("Discharge thresholds must be nondecreasing")
    if discharge > p99_discharge:
        return "TRIGGER_3"
    if discharge > p95_discharge:
        return "TRIGGER_2"
    if discharge > p90_discharge:
        return "TRIGGER_1"
    return "NONE"


def _as_utc_datetime(value: object) -> datetime:
    parsed = pd.Timestamp(value).to_pydatetime()
    if parsed.tzinfo is None:
        return parsed.replace(tzinfo=timezone.utc)
    return parsed.astimezone(timezone.utc)


def _as_date(value: object) -> date:
    if isinstance(value, datetime):
        return value.date()
    if isinstance(value, date):
        return value
    return pd.Timestamp(value).date()


def _record_is_stale(
    record: Mapping[str, object] | None,
    now: datetime,
    maximum_age_seconds: int,
) -> tuple[bool, int | None]:
    if record is None:
        return True, None
    fetched_at = _as_utc_datetime(record["fetched_at"])
    observation_date = _as_date(record["date"])
    now_utc = _as_utc_datetime(now)
    fetched_age = max(0, int((now_utc - fetched_at).total_seconds()))
    observation_age = max(
        0,
        int(
            (
                now_utc
                - datetime.combine(observation_date, time.min, tzinfo=timezone.utc)
            ).total_seconds()
        ),
    )
    age = max(fetched_age, observation_age)
    return (
        bool(record.get("is_stale"))
        or record.get("discharge") is None
        or age > maximum_age_seconds,
        age,
    )


def _rainfall_sum(
    observations: Mapping[date, float | None],
    end_date: date,
    window: int,
) -> float | None:
    required_dates = [
        end_date - pd.Timedelta(days=offset)
        for offset in range(1, window + 1)
    ]
    values = [observations.get(day) for day in required_dates]
    if any(value is None or not np.isfinite(value) for value in values):
        return None
    return float(sum(values))


def build_current_features(
    station_id: str,
    current: Mapping[str, object],
    recent_discharge: Sequence[Mapping[str, object]],
    recent_rainfall: Sequence[Mapping[str, object]],
) -> tuple[pd.DataFrame, date]:
    origin_date = _as_date(current["date"])
    discharge_by_date = {
        _as_date(record["date"]): (
            float(record["discharge"])
            if record.get("discharge") is not None
            and not record.get("is_stale", False)
            else None
        )
        for record in recent_discharge
    }
    discharge_by_date[origin_date] = float(current["discharge"])
    rainfall_by_date = {
        _as_date(record["date"]): (
            float(record["rainfall_mm"])
            if record.get("rainfall_mm") is not None
            and not record.get("is_stale", False)
            else None
        )
        for record in recent_rainfall
    }

    values: dict[str, object] = {
        "station": station_id,
        "discharge_today": float(current["discharge"]),
        "day_of_year": origin_date.timetuple().tm_yday,
    }
    for lag in (1, 2, 3, 7):
        values[f"discharge_lag_{lag}d"] = discharge_by_date.get(
            origin_date - pd.Timedelta(days=lag)
        )
    for window in (1, 3, 7):
        values[f"rainfall_sum_{window}d"] = _rainfall_sum(
            rainfall_by_date,
            origin_date,
            window,
        )
    return pd.DataFrame([values]), origin_date


class DischargePredictionService:
    def __init__(
        self,
        model_bundle: Mapping[str, object],
        maximum_data_age_seconds: int,
    ):
        self._metadata = model_bundle["metadata"]
        self._models = model_bundle["models"]
        self._maximum_data_age_seconds = maximum_data_age_seconds
        if maximum_data_age_seconds < 0:
            raise ValueError("Maximum data age must not be negative")

    def predict(
        self,
        station_id: str,
        inputs: Mapping[str, object],
        thresholds: Mapping[str, object] | None,
        now: datetime | None = None,
    ) -> dict[str, object]:
        current = inputs.get("current_discharge")
        current = current if isinstance(current, Mapping) else None
        current_value = current.get("discharge") if current else None
        current_stale, data_age = _record_is_stale(
            current,
            now or datetime.now(timezone.utc),
            self._maximum_data_age_seconds,
        )
        if current is None or current_value is None or current_stale:
            return {
                "status": "insufficient_current_data",
                "station_id": station_id,
                "reason": (
                    "No current discharge value is available."
                    if current is None or current_value is None
                    else (
                        "Current discharge data is marked stale."
                        if current.get("is_stale")
                        else "Current discharge data exceeds the allowed age."
                    )
                ),
                "model": {
                    "name": self._metadata["model_name"],
                    "version": self._metadata["version"],
                    "training_date": self._metadata["training_date"],
                },
                "current_data": (
                    {
                        "date": _as_date(current["date"]).isoformat(),
                        "source": current.get("source"),
                        "data_kind": current.get("data_kind"),
                        "data_age_seconds": data_age,
                        "maximum_data_age_seconds": (
                            self._maximum_data_age_seconds
                        ),
                        "is_stale": True,
                    }
                    if current is not None
                    else None
                ),
                "data_age_seconds": data_age,
                "maximum_data_age_seconds": self._maximum_data_age_seconds,
                "forecasts": [],
                "label": TRIGGER_LABEL,
            }
        if thresholds is None:
            raise ValueError(f"No historical discharge thresholds for {station_id}")

        recent_discharge = inputs.get("recent_discharge", [])
        recent_rainfall = inputs.get("recent_rainfall", [])
        feature_row, origin_date = build_current_features(
            station_id,
            current,
            recent_discharge,
            recent_rainfall,
        )
        forecasts = inputs.get("rainfall_forecasts", [])
        forecast_by_date = {
            _as_date(record["forecast_date"]): record
            for record in forecasts
        }
        metric_rows = self._metadata["metrics"]["per_station_horizon"]
        metric_by_station_horizon = {
            (row["station"], int(row["horizon_days"])): row
            for row in metric_rows
        }
        summary_by_horizon = {
            int(row["horizon_days"]): row
            for row in self._metadata["metrics"]["macro_summary"]
        }

        predictions = []
        for horizon in HORIZONS:
            model = self._models[horizon]
            columns = self._metadata["fitted_feature_columns_by_horizon"][
                str(horizon)
            ]
            raw_prediction = float(
                model.predict(feature_row.reindex(columns=columns))[0]
            )
            if not np.isfinite(raw_prediction):
                raise ValueError(
                    f"Model returned a non-finite value for horizon {horizon}"
                )
            prediction = max(0.0, raw_prediction)
            target_date = origin_date + pd.Timedelta(days=horizon)
            error = metric_by_station_horizon.get((station_id, horizon), {})
            historical_mae = error.get("mae_hist_gradient_boosting")
            error_source = "station_horizon"
            if historical_mae is None:
                historical_mae = summary_by_horizon[horizon].get(
                    "mae_macro_hist_gradient_boosting"
                )
                error_source = "horizon_macro"
            rainfall_record = forecast_by_date.get(target_date)
            rainfall_context = None
            if rainfall_record is not None:
                issued_at = _as_utc_datetime(rainfall_record["issued_at"])
                rainfall_age = max(
                    0,
                    int(
                        (
                            _as_utc_datetime(now or datetime.now(timezone.utc))
                            - issued_at
                        ).total_seconds()
                    ),
                )
                rainfall_context = {
                    "rainfall_mm": rainfall_record.get("rainfall_mm"),
                    "source": rainfall_record.get("source"),
                    "data_kind": rainfall_record.get("data_kind"),
                    "issued_at": issued_at.isoformat(),
                    "data_age_seconds": rainfall_age,
                    "is_stale": (
                        bool(rainfall_record.get("is_stale"))
                        or rainfall_record.get("rainfall_mm") is None
                        or rainfall_age > self._maximum_data_age_seconds
                    ),
                    "used_by_model": False,
                }

            if historical_mae is None or not np.isfinite(historical_mae):
                uncertainty = None
            else:
                error_value = float(historical_mae)
                uncertainty = {
                    "method": "historical held-out MAE; rough, not a confidence interval",
                    "historical_mae_m3s": error_value,
                    "historical_error_source": error_source,
                    "lower_m3s": max(0.0, prediction - error_value),
                    "upper_m3s": prediction + error_value,
                }

            rainfall_value = (
                rainfall_context["rainfall_mm"]
                if rainfall_context and not rainfall_context["is_stale"]
                else None
            )
            daily_level = classify_daily_flow(
                prediction,
                float(thresholds["p90_discharge"]),
                float(thresholds["p95_discharge"]),
                float(thresholds["p99_discharge"]),
                rainfall_value,
                FloodTriggerConfig.from_env(),
            )
            presentation = TRIGGER_PRESENTATION[daily_level]
            reasons = []
            if prediction > float(thresholds["p90_discharge"]):
                quantile = (
                    "p99_discharge"
                    if prediction > float(thresholds["p99_discharge"])
                    else "p95_discharge"
                    if prediction > float(thresholds["p95_discharge"])
                    else "p90_discharge"
                )
                reasons.append({
                    "name": "forecast_discharge_m3s",
                    "value": prediction,
                    "threshold": float(thresholds[quantile]),
                    "operator": ">",
                })
            if (
                daily_level == "TRIGGER_3"
                and rainfall_value is not None
            ):
                reasons.append({
                    "name": "forecast_rainfall_mm_24h",
                    "value": rainfall_value,
                    "threshold": FloodTriggerConfig.from_env().heavy_rain_mm_24h,
                    "operator": ">=",
                })
            predictions.append({
                "forecast_date": target_date.isoformat(),
                "horizon_days": horizon,
                "discharge_m3s": prediction,
                "trigger_level": daily_level,
                "trigger_label": presentation["label"],
                "trigger_color": presentation["color"],
                "reason_values": reasons,
                "thresholds_m3s": {
                    "p90": float(thresholds["p90_discharge"]),
                    "p95": float(thresholds["p95_discharge"]),
                    "p99": float(thresholds["p99_discharge"]),
                },
                "uncertainty": uncertainty,
                "rainfall_forecast_context": rainfall_context,
            })

        return {
            "status": "experimental_forecast",
            "station_id": station_id,
            "forecast_basis": "river discharge forecast; not a flood prediction",
            "label": TRIGGER_LABEL,
            "model": {
                "name": self._metadata["model_name"],
                "version": self._metadata["version"],
                "training_date": self._metadata["training_date"],
            },
            "current_data": {
                "date": origin_date.isoformat(),
                "discharge_m3s": float(current_value),
                "source": current.get("source"),
                "data_kind": current.get("data_kind"),
                "fetched_at": _as_utc_datetime(
                    current["fetched_at"]
                ).isoformat(),
                "data_age_seconds": data_age,
                "maximum_data_age_seconds": self._maximum_data_age_seconds,
                "is_stale": False,
            },
            "source_limitation": SOURCE_LIMITATION,
            "feature_inputs": {
                "missing": [
                    feature
                    for feature in DISCHARGE_FEATURES
                    if feature_row.iloc[0].get(feature) is None
                    or pd.isna(feature_row.iloc[0].get(feature))
                ],
                "rainfall_forecasts_are_context_only": True,
            },
            "threshold_history": {
                "method": "station historical daily discharge quantiles",
                "history_count": int(thresholds["history_count"]),
                "history_start": _as_date(thresholds["history_start"]).isoformat(),
                "history_end": _as_date(thresholds["history_end"]).isoformat(),
            },
            "forecasts": predictions,
        }
