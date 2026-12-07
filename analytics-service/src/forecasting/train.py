import argparse
import json
import os
from datetime import datetime, timezone
from pathlib import Path

import joblib
import pandas as pd

from .features import (
    DISCHARGE_FEATURES,
    build_feature_table,
    load_discharge_data,
    load_rainfall_grid,
    map_nearest_grid_rainfall,
)
from .registry import register_model
from .training import MODEL_NAME, MODEL_VERSION, TEST_YEARS, train_and_evaluate

SERVICE_ROOT = Path(__file__).resolve().parents[2]
REPOSITORY_ROOT = SERVICE_ROOT.parent
DEFAULT_DISCHARGE_FILE = (
    REPOSITORY_ROOT / "datasets" / "raw" / "maharashtra_river_discharge.csv"
)
DEFAULT_RAINFALL_FILE = (
    REPOSITORY_ROOT / "datasets" / "raw" / "RFone_imd_rf_1x1_2024.nc"
)
DEFAULT_MODELS_DIR = SERVICE_ROOT / "models"
DEFAULT_DATABASE_URL = (
    "postgresql://disaster:localdev@database:5432/disaster_intelligence"
)


def _markdown_table(frame: pd.DataFrame) -> str:
    headers = [str(column) for column in frame.columns]

    def format_value(value) -> str:
        if pd.isna(value):
            return "n/a"
        if isinstance(value, (float,)):
            return f"{value:.3f}"
        return str(value)

    rows = [
        [format_value(value) for value in row]
        for row in frame.itertuples(index=False, name=None)
    ]
    divider = ["---"] * len(headers)
    lines = [
        "| " + " | ".join(headers) + " |",
        "| " + " | ".join(divider) + " |",
    ]
    lines.extend("| " + " | ".join(row) + " |" for row in rows)
    return "\n".join(lines)


def _write_model_card(
    output_path: Path,
    metadata: dict,
    summary: pd.DataFrame,
    metrics: pd.DataFrame,
) -> None:
    summary_table = _markdown_table(summary)
    measured = metrics.loc[metrics["test_count"] > 0]
    model_mae = measured["mae_hist_gradient_boosting"]
    persistence_mae = measured["mae_persistence"]
    seasonal_mae = measured["mae_seasonal_average"]
    persistence_comparable = model_mae.notna() & persistence_mae.notna()
    seasonal_comparable = model_mae.notna() & seasonal_mae.notna()
    persistence_wins = int(
        (model_mae[persistence_comparable] < persistence_mae[persistence_comparable]).sum()
    )
    seasonal_wins = int(
        (model_mae[seasonal_comparable] < seasonal_mae[seasonal_comparable]).sum()
    )
    persistence_total = int(persistence_comparable.sum())
    seasonal_total = int(seasonal_comparable.sum())

    comparisons = measured.assign(
        best_baseline_mae=measured[
            ["mae_persistence", "mae_seasonal_average"]
        ].min(axis=1),
    )
    comparisons["mae_gap_vs_best_baseline"] = (
        comparisons["mae_hist_gradient_boosting"]
        - comparisons["best_baseline_mae"]
    )
    poor_cases = comparisons.loc[
        comparisons["mae_gap_vs_best_baseline"] > 0
    ].sort_values("mae_gap_vs_best_baseline", ascending=False).head(5)
    if poor_cases.empty:
        poor_cases_text = (
            "No station-horizon pair in this test split had higher MAE than "
            "both baselines. This does not establish performance on future data."
        )
    else:
        poor_cases_text = "\n".join(
            "- {station}, +{horizon_days} day(s): model MAE {model:.3f}; "
            "persistence {persistence:.3f}; seasonal {seasonal:.3f} "
            "(n={count}).".format(
                station=row.station,
                horizon_days=int(row.horizon_days),
                model=row.mae_hist_gradient_boosting,
                persistence=row.mae_persistence,
                seasonal=row.mae_seasonal_average,
                count=int(row.test_count),
            )
            for row in poor_cases.itertuples(index=False)
        )

    text = f"""# River discharge forecasting model card

## Purpose and status

This experimental model forecasts station discharge values one to seven days
ahead. It does **not** predict floods, issue warnings, or replace emergency
services. The model is not a validated operational forecasting system.

## Data and feature construction

- Discharge: `{metadata['discharge_source']}`, {metadata['discharge_start']} to
  {metadata['discharge_end']}; same-station, same-calendar-day duplicate
  observations are combined by their median.
- Rainfall: `{metadata['rainfall_source']}`, {metadata['rainfall_start']} to
  {metadata['rainfall_end']}. Each station uses its nearest grid-cell center
  by haversine distance on the 1-degree latitude/longitude grid. Rainfall outside
  the supplied 2024 grid dates, and missing cell values, remain missing; they
  are not filled with zero.
- Features: discharge on the forecast-origin day, discharge lags of 1, 2, 3,
  and 7 calendar days, rainfall sums over the last 1, 3, and 7 **completed**
  days, day of year, and station identity. Rainfall windows end on the day
  before the forecast origin to avoid using incomplete same-day rainfall.
- The rainfall dataset covers 2024 only, while this time split's training
  targets end in 2020. Rainfall features are therefore entirely missing in
  training and are excluded from the fitted estimators as non-informative.
  The trained models use discharge history, day of year, and station identity;
  they do not currently use rainfall.
- Targets are discharge at the exact calendar date +1 through +7 days. A
  missing calendar-day target is excluded rather than replaced by the next
  recorded observation.

## Evaluation

The split is chronological: target dates before
{metadata['test_start']} train the models; target dates on or after that date
are held out. The latest five calendar years are the test period. A sample is
assigned using its target date, so training labels cannot cross into the test
period. No random split or random early-stopping validation is used.

The table below gives unweighted macro-averages across stations with test
observations. The per-station, per-horizon scores are in
[`evaluation_metrics.md`](./evaluation_metrics.md) and
`evaluation_metrics.csv`; each row includes the test count and MAE, RMSE, and
NSE for persistence, seasonal average, and HistGradientBoosting. The seasonal
baseline averages training targets for the same station and target day of
year, falling back to the station average and then the global average when
needed.

{summary_table}

HistGradientBoosting has lower MAE than persistence in {persistence_wins} of
{persistence_total} comparable station-horizon pairs, and lower MAE than the
seasonal average in {seasonal_wins} of {seasonal_total} pairs. It does not
beat every baseline. NSE is undefined for station-horizon subsets with fewer
than two observations or zero observed variance.

## Limits and weak cases

The rainfall grid covers 2024 only, so the rainfall features are excluded
from the current fitted models because they have no training variation.
Results are especially uncertain for stations with sparse or seasonal
discharge records, long observation gaps, changing station coordinates, and
horizons with few test targets. The selected nearest 1-degree grid cell may not
represent local rainfall. This evaluation is historical and does not
demonstrate performance under future climate or operational conditions.

Station-horizon pairs where the model has higher MAE than both baselines are
not hidden; the five largest gaps against the better baseline are:

{poor_cases_text}

## Artifact

- Version: `{metadata['version']}`
- Training date: `{metadata['training_date']}`
- Artifact: `{metadata['artifact_path']}`
- Registry table: PostgreSQL `model_registry`
"""
    output_path.write_text(text, encoding="utf-8")


def train_and_save(
    models_dir: Path = DEFAULT_MODELS_DIR,
    discharge_file: Path = DEFAULT_DISCHARGE_FILE,
    rainfall_file: Path = DEFAULT_RAINFALL_FILE,
    database_url: str | None = None,
    register: bool = True,
    test_years: int = TEST_YEARS,
) -> dict:
    daily_discharge, station_coordinates = load_discharge_data(discharge_file)
    rainfall_grid = load_rainfall_grid(rainfall_file)
    daily_rainfall = map_nearest_grid_rainfall(
        station_coordinates,
        rainfall_grid,
    )
    features = build_feature_table(daily_discharge, daily_rainfall)
    results = train_and_evaluate(features, test_years=test_years)
    trained_at = datetime.now(timezone.utc)
    artifact_name = f"river_discharge_hist_gradient_boosting_v{MODEL_VERSION}.joblib"
    artifact_path = models_dir / artifact_name
    try:
        stored_artifact_path = str(
            artifact_path.resolve().relative_to(SERVICE_ROOT.resolve())
        ).replace("\\", "/")
    except ValueError:
        stored_artifact_path = str(artifact_path.resolve())

    rainfall_dates = pd.to_datetime(daily_rainfall["date"])
    metadata = {
        "model_name": MODEL_NAME,
        "version": MODEL_VERSION,
        "training_date": trained_at.date().isoformat(),
        "trained_at": trained_at.isoformat(),
        "artifact_path": stored_artifact_path,
        "discharge_source": "datasets/raw/maharashtra_river_discharge.csv",
        "discharge_start": str(daily_discharge["date"].min().date()),
        "discharge_end": str(daily_discharge["date"].max().date()),
        "rainfall_source": "datasets/raw/RFone_imd_rf_1x1_2024.nc",
        "rainfall_start": rainfall_dates.min().date().isoformat(),
        "rainfall_end": rainfall_dates.max().date().isoformat(),
        "rainfall_mapping": "nearest grid-cell center by haversine distance",
        "feature_columns": ["station", *DISCHARGE_FEATURES],
        "fitted_feature_columns_by_horizon": (
            results["feature_columns_by_horizon"]
        ),
        "rainfall_features_excluded_from_current_models": True,
        "horizons_days": list(range(1, 8)),
        "test_start": results["test_start"].date().isoformat(),
        "test_years": test_years,
        "split_details": results["split_details"],
        "metrics": {
            "macro_summary": json.loads(
                results["summary"].to_json(orient="records")
            ),
            "per_station_horizon": json.loads(
                results["metrics"].to_json(orient="records")
            ),
        },
        "test_station_horizon_pairs": int(
            results["metrics"]["test_count"].gt(0).sum()
        ),
    }

    models_dir.mkdir(parents=True, exist_ok=True)
    joblib.dump(
        {"metadata": metadata, "models": results["models"]},
        artifact_path,
        compress=3,
    )
    results["metrics"].to_csv(
        models_dir / "evaluation_metrics.csv",
        index=False,
        float_format="%.6f",
    )
    (models_dir / "evaluation_metrics.md").write_text(
        "# Per-station, per-horizon evaluation metrics\n\n"
        "Each row reports the test count and MAE, RMSE, and NSE for each "
        "baseline and the HistGradientBoosting model. Rows with a test count "
        "of zero have no test observations and therefore no metrics.\n\n"
        + _markdown_table(results["metrics"])
        + "\n",
        encoding="utf-8",
    )
    (models_dir / "metadata.json").write_text(
        json.dumps(metadata, indent=2, allow_nan=False),
        encoding="utf-8",
    )
    _write_model_card(
        models_dir / "MODEL_CARD.md",
        metadata,
        results["summary"],
        results["metrics"],
    )

    if register:
        resolved_database_url = (
            database_url
            or os.getenv("DATABASE_URL")
            or DEFAULT_DATABASE_URL
        )
        register_model(resolved_database_url, metadata)

    return {"metadata": metadata, **results}


def main() -> None:
    parser = argparse.ArgumentParser(
        description="Train and evaluate the experimental discharge model"
    )
    parser.add_argument(
        "--skip-registry",
        action="store_true",
        help="Save local artifacts without writing to PostgreSQL",
    )
    parser.add_argument(
        "--test-years",
        type=int,
        default=TEST_YEARS,
        help="Number of latest calendar years reserved for testing",
    )
    args = parser.parse_args()
    result = train_and_save(
        register=not args.skip_registry,
        test_years=args.test_years,
    )
    print(result["summary"].to_string(index=False))
    print(f"Saved artifacts under {DEFAULT_MODELS_DIR}")


if __name__ == "__main__":
    main()
