"""Shared flood and drought trigger classification."""

from __future__ import annotations

import os
from dataclasses import dataclass
from datetime import date, datetime, timedelta, timezone
from typing import Mapping, Sequence


TRIGGER_PRESENTATION = {
    "NONE": {"label": "None", "color": "#64748b"},
    "TRIGGER_1": {"label": "Trigger 1 · Watch", "color": "#eab308"},
    "TRIGGER_2": {"label": "Trigger 2 · Warning", "color": "#f97316"},
    "TRIGGER_3": {"label": "Trigger 3 · Severe", "color": "#dc2626"},
    "INSUFFICIENT_DATA": {
        "label": "Insufficient data",
        "color": "#94a3b8",
    },
}

FLOOD_LABEL = (
    "high-flow trigger, model-based advisory, not a flood warning"
)
DROUGHT_LABEL = (
    "drought trigger, indicator only, not an official drought declaration"
)


@dataclass(frozen=True)
class FloodTriggerConfig:
    p90_quantile: float = 0.90
    p95_quantile: float = 0.95
    p99_quantile: float = 0.99
    heavy_rain_mm_24h: float = 64.5
    maximum_data_age_seconds: int = 36 * 60 * 60

    def __post_init__(self) -> None:
        quantiles = (self.p90_quantile, self.p95_quantile, self.p99_quantile)
        if not (0 < quantiles[0] < quantiles[1] < quantiles[2] < 1):
            raise ValueError("Flood discharge quantiles must be increasing in (0, 1)")
        if self.heavy_rain_mm_24h < 0:
            raise ValueError("Heavy-rain threshold must not be negative")
        if self.maximum_data_age_seconds < 0:
            raise ValueError("Maximum data age must not be negative")

    @classmethod
    def from_env(cls) -> FloodTriggerConfig:
        return cls(
            p90_quantile=float(os.getenv("FLOOD_P90_QUANTILE", "0.90")),
            p95_quantile=float(os.getenv("FLOOD_P95_QUANTILE", "0.95")),
            p99_quantile=float(os.getenv("FLOOD_P99_QUANTILE", "0.99")),
            heavy_rain_mm_24h=float(
                os.getenv("FLOOD_HEAVY_RAIN_MM_24H", "64.5")
            ),
            maximum_data_age_seconds=int(
                os.getenv("TRIGGER_MAX_DATA_AGE_SECONDS", str(36 * 60 * 60))
            ),
        )


@dataclass(frozen=True)
class DroughtTriggerConfig:
    spi_minimum_years: int = 30
    seasonal_deficit_minimum_years: int = 10
    station_low_flow_minimum_years: int = 10
    spi_window_months: int = 3
    season_start_month: int = 6
    season_end_month: int = 9
    dry_day_rainfall_mm: float = 1.0
    maximum_data_age_seconds: int = 36 * 60 * 60

    def __post_init__(self) -> None:
        if self.spi_minimum_years < 1 or self.seasonal_deficit_minimum_years < 1:
            raise ValueError("Drought baseline lengths must be positive")
        if self.station_low_flow_minimum_years < 1:
            raise ValueError("Station low-flow baseline must be positive")
        if not 1 <= self.spi_window_months <= 24:
            raise ValueError("SPI window must be between 1 and 24 months")
        if not (
            1 <= self.season_start_month <= 12
            and 1 <= self.season_end_month <= 12
        ):
            raise ValueError("Season months must be between 1 and 12")
        if self.dry_day_rainfall_mm < 0 or self.maximum_data_age_seconds < 0:
            raise ValueError("Rainfall and freshness limits must not be negative")

    @classmethod
    def from_env(cls) -> DroughtTriggerConfig:
        return cls(
            spi_minimum_years=int(os.getenv("DROUGHT_SPI_MINIMUM_YEARS", "30")),
            seasonal_deficit_minimum_years=int(
                os.getenv("DROUGHT_DEFICIT_MINIMUM_YEARS", "10")
            ),
            station_low_flow_minimum_years=int(
                os.getenv("DROUGHT_STATION_LOW_FLOW_MINIMUM_YEARS", "10")
            ),
            spi_window_months=int(os.getenv("DROUGHT_SPI_WINDOW_MONTHS", "3")),
            season_start_month=int(
                os.getenv("DROUGHT_SEASON_START_MONTH", "6")
            ),
            season_end_month=int(os.getenv("DROUGHT_SEASON_END_MONTH", "9")),
            dry_day_rainfall_mm=float(
                os.getenv("DROUGHT_DRY_DAY_RAINFALL_MM", "1.0")
            ),
            maximum_data_age_seconds=int(
                os.getenv("TRIGGER_MAX_DATA_AGE_SECONDS", str(36 * 60 * 60))
            ),
        )


def _result(
    hazard: str,
    level: str,
    reasons: list[dict[str, object]],
    computed_at: datetime,
    missing: list[str] | None = None,
) -> dict[str, object]:
    presentation = TRIGGER_PRESENTATION[level]
    return {
        "hazard": hazard,
        "trigger_level": level,
        "trigger_label": presentation["label"],
        "color": presentation["color"],
        "label": FLOOD_LABEL if hazard == "FLOOD" else DROUGHT_LABEL,
        "reason_values": reasons,
        "missing_inputs": missing or [],
        "computed_at": computed_at.astimezone(timezone.utc).isoformat(),
    }


def _is_fresh(record: Mapping[str, object], maximum_age: int) -> bool:
    if record.get("is_stale") is True:
        return False
    age = record.get("data_age_seconds")
    return (
        age is not None
        and isinstance(age, (int, float))
        and age <= maximum_age
    )


def classify_flood(
    current: Mapping[str, object] | None,
    forecasts: Sequence[Mapping[str, object]],
    thresholds: Mapping[str, object] | None,
    config: FloodTriggerConfig,
    now: datetime | None = None,
) -> dict[str, object]:
    computed_at = now or datetime.now(timezone.utc)
    if computed_at.tzinfo is None:
        computed_at = computed_at.replace(tzinfo=timezone.utc)
    missing: list[str] = []

    if current is None or current.get("discharge_m3s") is None:
        missing.append("current_discharge")
    elif not _is_fresh(current, config.maximum_data_age_seconds):
        missing.append("fresh_current_discharge")

    if thresholds is None:
        missing.append("station_discharge_thresholds")
    else:
        for key in ("p90_discharge", "p95_discharge", "p99_discharge"):
            if thresholds.get(key) is None:
                missing.append(key)

    dates = [computed_at.date() + timedelta(days=offset) for offset in range(1, 4)]
    forecast_by_date = {
        str(item.get("forecast_date")): item for item in forecasts
    }
    selected = [forecast_by_date.get(day.isoformat()) for day in dates]
    if any(item is None for item in selected):
        missing.append("three_consecutive_discharge_forecast_days")

    valid_forecasts: list[Mapping[str, object]] = []
    for day, item in zip(dates, selected):
        if item is None:
            continue
        if item.get("discharge_m3s") is None:
            missing.append(f"discharge_forecast:{day.isoformat()}")
            continue
        rainfall = item.get("rainfall_forecast")
        if not isinstance(rainfall, Mapping):
            missing.append(f"rainfall_forecast:{day.isoformat()}")
        elif rainfall.get("rainfall_mm") is None or not _is_fresh(
            rainfall,
            config.maximum_data_age_seconds,
        ):
            missing.append(f"fresh_rainfall_forecast:{day.isoformat()}")
        valid_forecasts.append(item)

    if missing:
        return _result(
            "FLOOD",
            "INSUFFICIENT_DATA",
            [],
            computed_at,
            sorted(set(missing)),
        )

    assert thresholds is not None
    p90 = float(thresholds["p90_discharge"])
    p95 = float(thresholds["p95_discharge"])
    p99 = float(thresholds["p99_discharge"])
    if not (0 <= p90 <= p95 <= p99):
        raise ValueError("Station discharge thresholds must be nondecreasing")

    values = [float(item["discharge_m3s"]) for item in valid_forecasts]
    rains = [
        float(item["rainfall_forecast"]["rainfall_mm"])
        for item in valid_forecasts
    ]
    if any(value < 0 for value in values + rains):
        raise ValueError("Discharge and rainfall values must not be negative")

    p99_days = [i for i, value in enumerate(values) if value > p99]
    p95_consecutive = all(value > p95 for value in values)
    heavy_rain_days = [
        i for i, value in enumerate(rains)
        if value >= config.heavy_rain_mm_24h
    ]
    reasons: list[dict[str, object]] = []
    level = "NONE"

    if p99_days:
        level = "TRIGGER_3"
        index = p99_days[0]
        reasons.append({
            "name": "forecast_discharge_m3s",
            "value": values[index],
            "threshold": p99,
            "operator": ">",
            "date": dates[index].isoformat(),
        })
    elif p95_consecutive and heavy_rain_days:
        level = "TRIGGER_3"
        reasons.extend({
            "name": "forecast_discharge_m3s",
            "value": value,
            "threshold": p95,
            "operator": ">",
            "date": day.isoformat(),
        } for day, value in zip(dates, values))
    elif any(value > p95 for value in values):
        level = "TRIGGER_2"
        index = next(i for i, value in enumerate(values) if value > p95)
        reasons.append({
            "name": "forecast_discharge_m3s",
            "value": values[index],
            "threshold": p95,
            "operator": ">",
            "date": dates[index].isoformat(),
        })
    elif all(value > p90 for value in values):
        level = "TRIGGER_2"
        reasons.extend({
            "name": "forecast_discharge_m3s",
            "value": value,
            "threshold": p90,
            "operator": ">",
            "date": day.isoformat(),
        } for day, value in zip(dates, values))
    elif any(value > p90 for value in values):
        level = "TRIGGER_1"
        index = next(i for i, value in enumerate(values) if value > p90)
        reasons.append({
            "name": "forecast_discharge_m3s",
            "value": values[index],
            "threshold": p90,
            "operator": ">",
            "date": dates[index].isoformat(),
        })

    if level == "TRIGGER_3" and heavy_rain_days:
        index = heavy_rain_days[0]
        reasons.append({
            "name": "forecast_rainfall_mm_24h",
            "value": rains[index],
            "threshold": config.heavy_rain_mm_24h,
            "operator": ">=",
            "date": dates[index].isoformat(),
        })

    return _result("FLOOD", level, reasons, computed_at)


def classify_drought(
    inputs: Mapping[str, object],
    config: DroughtTriggerConfig,
    now: datetime | None = None,
) -> dict[str, object]:
    computed_at = now or datetime.now(timezone.utc)
    if computed_at.tzinfo is None:
        computed_at = computed_at.replace(tzinfo=timezone.utc)
    required = (
        "spi",
        "spi_years",
        "seasonal_rainfall_deficit_pct",
        "deficit_years",
        "dry_spell_days",
        "low_flow",
        "low_flow_history_years",
        "data_age_seconds",
    )
    missing = [
        key for key in required
        if inputs.get(key) is None
    ]
    if inputs.get("is_stale") is True:
        missing.append("fresh_observations")
    if (
        inputs.get("spi_years", 0) < config.spi_minimum_years
    ):
        missing.append("spi_baseline_years")
    if (
        inputs.get("deficit_years", 0)
        < config.seasonal_deficit_minimum_years
    ):
        missing.append("seasonal_deficit_baseline_years")
    if (
        inputs.get("low_flow_history_years", 0)
        < config.station_low_flow_minimum_years
    ):
        missing.append("station_low_flow_baseline_years")
    age = inputs.get("data_age_seconds")
    if (
        age is not None
        and isinstance(age, (int, float))
        and age > config.maximum_data_age_seconds
    ):
        missing.append("fresh_observations")
    if missing:
        return _result(
            "DROUGHT",
            "INSUFFICIENT_DATA",
            [],
            computed_at,
            sorted(set(missing)),
        )

    spi = float(inputs["spi"])
    deficit = float(inputs["seasonal_rainfall_deficit_pct"])
    dry_days = int(inputs["dry_spell_days"])
    low_flow = inputs["low_flow"]
    if not isinstance(low_flow, bool):
        raise ValueError("low_flow must be a boolean")
    if deficit < 0 or dry_days < 0:
        raise ValueError("Drought input values must not be negative")
    flow_reasons = inputs.get("low_flow_reason_values", [])
    if not isinstance(flow_reasons, list):
        flow_reasons = []
    reasons: list[dict[str, object]] = []

    severe_climate = spi < -2 or deficit > 50
    warning_climate = spi < -1.5 or deficit > 40
    watch_climate = spi < -1 or deficit > 25
    if severe_climate and low_flow and dry_days > 21:
        level = "TRIGGER_3"
        reasons.extend(_climate_reasons(spi, deficit, -2, 50))
        reasons.extend(flow_reasons)
        reasons.extend(_dry_reason(dry_days, 21))
    elif warning_climate and (low_flow or dry_days > 14):
        level = "TRIGGER_2"
        reasons.extend(_climate_reasons(spi, deficit, -1.5, 40))
        if low_flow:
            reasons.extend(flow_reasons)
        if dry_days > 14:
            reasons.extend(_dry_reason(dry_days, 14))
    elif watch_climate:
        level = "TRIGGER_1"
        reasons.extend(_climate_reasons(spi, deficit, -1, 25))
    else:
        level = "NONE"

    return _result("DROUGHT", level, reasons, computed_at)


def _climate_reasons(
    spi: float,
    deficit: float,
    spi_threshold: float,
    deficit_threshold: float,
) -> list[dict[str, object]]:
    reasons = []
    if spi < spi_threshold:
        reasons.append({
            "name": "spi",
            "value": spi,
            "threshold": spi_threshold,
            "operator": "<",
        })
    if deficit > deficit_threshold:
        reasons.append({
            "name": "seasonal_rainfall_deficit_pct",
            "value": deficit,
            "threshold": deficit_threshold,
            "operator": ">",
        })
    return reasons


def _dry_reason(dry_days: int, dry_threshold: int) -> list[dict[str, object]]:
    return [{
        "name": "dry_spell_days",
        "value": dry_days,
        "threshold": dry_threshold,
        "operator": ">",
    }]          