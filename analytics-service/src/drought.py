"""Drought baseline calculations with explicit completeness checks."""

from __future__ import annotations

from datetime import datetime, time, timezone
from typing import Any

import numpy as np
import pandas as pd

from .triggers import DroughtTriggerConfig, classify_drought


def _monthly_totals(daily: pd.Series) -> dict[pd.Period, float | None]:
    if daily.empty:
        return {}
    full = daily.copy()
    full.index = pd.DatetimeIndex(full.index).normalize()
    full = full.sort_index().asfreq("D")
    first = full.index.min().to_period("M")
    last = full.index.max().to_period("M")
    monthly: dict[pd.Period, float | None] = {}
    for period in pd.period_range(first, last, freq="M"):
        start = period.start_time.normalize()
        end = period.end_time.normalize()
        values = full.loc[start:end]
        if (
            len(values) != period.days_in_month
            or not np.isfinite(values.to_numpy(dtype=float)).all()
        ):
            monthly[period] = None
        else:
            monthly[period] = float(values.sum())
    return monthly


def _spi_value(
    monthly: dict[pd.Period, float | None],
    window_months: int,
    minimum_years: int,
) -> tuple[float | None, int]:
    if not monthly:
        return None, 0
    periods = sorted(monthly)
    windows: dict[pd.Period, float] = {}
    for index in range(window_months - 1, len(periods)):
        selected = periods[index - window_months + 1:index + 1]
        if any(monthly[period] is None for period in selected):
            continue
        if any(
            selected[offset].ordinal + 1 != selected[offset + 1].ordinal
            for offset in range(len(selected) - 1)
        ):
            continue
        windows[periods[index]] = float(
            sum(monthly[period] for period in selected)
        )
    if not windows:
        return None, 0

    reference = max(windows)
    comparable = [
        value for period, value in windows.items()
        if period.month == reference.month
    ]
    years = len(comparable)
    if years < minimum_years:
        return None, years

    from scipy.stats import gamma, norm

    values = np.asarray(comparable, dtype=float)
    positive = values[values > 0]
    if positive.size < 2 or not np.isfinite(values).all():
        return None, years
    try:
        shape, _location, scale = gamma.fit(positive, floc=0)
    except (ValueError, FloatingPointError):
        return None, years
    if not np.isfinite([shape, scale]).all() or shape <= 0 or scale <= 0:
        return None, years

    zero_probability = float(np.count_nonzero(values <= 0) / values.size)
    probability = zero_probability + (1 - zero_probability) * gamma.cdf(
        windows[reference],
        shape,
        loc=0,
        scale=scale,
    )
    epsilon = np.finfo(float).eps
    spi = float(norm.ppf(np.clip(probability, epsilon, 1 - epsilon)))
    return (spi if np.isfinite(spi) else None), years


def _season_window(
    season_year: int,
    config: DroughtTriggerConfig,
    cutoff: pd.Timestamp | None = None,
) -> tuple[pd.Timestamp, pd.Timestamp]:
    start = pd.Timestamp(
        year=season_year,
        month=config.season_start_month,
        day=1,
    )
    end_year = (
        season_year
        if config.season_end_month >= config.season_start_month
        else season_year + 1
    )
    end = pd.Timestamp(
        year=end_year,
        month=config.season_end_month,
        day=1,
    ) + pd.offsets.MonthEnd(0)
    return start, min(end, cutoff) if cutoff is not None else end


def _season_deficit(
    daily: pd.Series,
    config: DroughtTriggerConfig,
) -> tuple[float | None, int]:
    if daily.empty:
        return None, 0
    full = daily.copy()
    full.index = pd.DatetimeIndex(full.index).normalize()
    full = full.sort_index().asfreq("D")
    latest = full.last_valid_index()
    if latest is None:
        return None, 0
    season_year = latest.year
    if latest.month < config.season_start_month:
        season_year -= 1
    current_start, current_end = _season_window(
        season_year,
        config,
        latest,
    )
    if current_end < current_start:
        return None, 0
    current_values = full.loc[current_start:current_end]
    expected_current_days = (current_end - current_start).days + 1
    if (
        len(current_values) != expected_current_days
        or not np.isfinite(current_values.to_numpy(dtype=float)).all()
    ):
        return None, 0
    current_total = float(current_values.sum())

    baseline_totals = []
    for year in range(int(full.index.min().year), season_year):
        baseline_start, baseline_end = _season_window(
            year,
            config,
            pd.Timestamp(
                year=year if current_end.year == season_year else year + 1,
                month=current_end.month,
                day=current_end.day,
            ),
        )
        values = full.loc[baseline_start:baseline_end]
        expected_days = (baseline_end - baseline_start).days + 1
        if (
            len(values) == expected_days
            and np.isfinite(values.to_numpy(dtype=float)).all()
        ):
            baseline_totals.append(float(values.sum()))

    years = len(baseline_totals)
    if years < config.seasonal_deficit_minimum_years:
        return None, years
    baseline_mean = float(np.mean(baseline_totals))
    if baseline_mean <= 0:
        return None, years
    return (baseline_mean - current_total) / baseline_mean * 100.0, years


def _dry_spell_days(
    daily: pd.Series,
    threshold_mm: float,
) -> int | None:
    if daily.empty:
        return None
    series = daily.copy()
    series.index = pd.DatetimeIndex(series.index).normalize()
    series = series.sort_index().asfreq("D")
    latest = series.last_valid_index()
    if latest is None:
        return None
    count = 0
    cursor = latest
    while cursor in series.index:
        value = series.loc[cursor]
        if not np.isfinite(value) or value >= threshold_mm:
            break
        count += 1
        cursor -= pd.Timedelta(days=1)
    return count


def assess_district_rainfall(
    daily_rainfall: pd.Series,
    cell_count: int,
    config: DroughtTriggerConfig,
    now: datetime | None = None,
) -> dict[str, Any]:
    computed_at = now or datetime.now(timezone.utc)
    if computed_at.tzinfo is None:
        computed_at = computed_at.replace(tzinfo=timezone.utc)
    series = daily_rainfall.dropna().copy()
    series.index = pd.DatetimeIndex(series.index).normalize()
    series = series.sort_index()
    spi, spi_years = _spi_value(
        _monthly_totals(series),
        config.spi_window_months,
        config.spi_minimum_years,
    )
    deficit, deficit_years = _season_deficit(series, config)
    dry_days = _dry_spell_days(series, config.dry_day_rainfall_mm)
    latest = series.last_valid_index()
    age = (
        max(
            0,
            int(
                (
                    computed_at
                    - datetime.combine(
                        latest.date(),
                        time.min,
                        tzinfo=timezone.utc,
                    )
                ).total_seconds(),
            ),
        )
        if latest is not None
        else None
    )
    observed_years = int(series.index.year.nunique()) if not series.empty else 0
    inputs = {
        "spi": spi,
        "spi_years": spi_years,
        "seasonal_rainfall_deficit_pct": deficit,
        "deficit_years": deficit_years,
        "dry_spell_days": dry_days,
        "low_flow": None,
        "low_flow_history_years": 0,
        "data_age_seconds": age,
        "is_stale": age is None or age > config.maximum_data_age_seconds,
    }
    if cell_count == 0:
        inputs["is_stale"] = True
    result = classify_drought(inputs, config, computed_at)
    return {
        **result,
        "cell_count": cell_count,
        "spi": spi,
        "spi_years": spi_years,
        "spi_minimum_years": config.spi_minimum_years,
        "seasonal_rainfall_deficit_pct": deficit,
        "deficit_years": deficit_years,
        "deficit_minimum_years": config.seasonal_deficit_minimum_years,
        "dry_spell_days": dry_days,
        "observed_rainfall_years": observed_years,
        "data_age_seconds": age,
        "latest_rainfall_date": (
            latest.date().isoformat() if latest is not None else None
        ),
    }          