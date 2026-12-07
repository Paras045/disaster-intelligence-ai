from collections.abc import Sequence

import numpy as np
import pandas as pd
from sklearn.compose import ColumnTransformer
from sklearn.ensemble import HistGradientBoostingRegressor
from sklearn.pipeline import Pipeline
from sklearn.preprocessing import OneHotEncoder

from .features import DISCHARGE_FEATURES, HORIZONS

MODEL_NAME = "river_discharge_hist_gradient_boosting"
MODEL_VERSION = "1.0.0"
TEST_YEARS = 5


def split_by_target_date(
    features: pd.DataFrame,
    horizon: int,
    test_start: pd.Timestamp,
) -> tuple[pd.DataFrame, pd.DataFrame]:
    target_column = f"target_{horizon}d"
    target_date_column = f"target_date_{horizon}d"
    eligible = features.loc[features[target_column].notna()]
    train = eligible.loc[eligible[target_date_column] < test_start].copy()
    test = eligible.loc[eligible[target_date_column] >= test_start].copy()
    return train, test


def _build_model(numeric_features: Sequence[str]) -> Pipeline:
    preprocessor = ColumnTransformer(
        transformers=[
            (
                "station",
                OneHotEncoder(handle_unknown="ignore", sparse_output=False),
                ["station"],
            ),
            ("numeric", "passthrough", numeric_features),
        ],
        sparse_threshold=0,
    )
    regressor = HistGradientBoostingRegressor(
        learning_rate=0.08,
        max_iter=100,
        max_leaf_nodes=15,
        min_samples_leaf=30,
        l2_regularization=1.0,
        early_stopping=False,
        random_state=42,
    )
    return Pipeline([
        ("features", preprocessor),
        ("model", regressor),
    ])


def _seasonal_average(
    train: pd.DataFrame,
    test: pd.DataFrame,
    target_column: str,
    target_date_column: str,
) -> np.ndarray:
    history = train[["station", target_date_column, target_column]].copy()
    history["target_day_of_year"] = pd.to_datetime(
        history[target_date_column]
    ).dt.day_of_year
    seasonal = history.groupby(
        ["station", "target_day_of_year"]
    )[target_column].mean()
    station_average = history.groupby("station")[target_column].mean()
    global_average = float(history[target_column].mean())

    predictions = []
    for station, target_date in zip(
        test["station"],
        pd.to_datetime(test[target_date_column]),
    ):
        seasonal_key = (station, target_date.day_of_year)
        if seasonal_key in seasonal.index:
            predictions.append(float(seasonal.loc[seasonal_key]))
        elif station in station_average.index:
            predictions.append(float(station_average.loc[station]))
        else:
            predictions.append(global_average)
    return np.asarray(predictions, dtype=float)


def _regression_metrics(
    actual: Sequence[float],
    predicted: Sequence[float],
) -> dict[str, float | None]:
    actual_values = np.asarray(actual, dtype=float)
    predicted_values = np.asarray(predicted, dtype=float)
    valid = np.isfinite(actual_values) & np.isfinite(predicted_values)
    actual_values = actual_values[valid]
    predicted_values = predicted_values[valid]
    if actual_values.size == 0:
        return {"mae": None, "rmse": None, "nse": None}

    errors = actual_values - predicted_values
    denominator = np.square(actual_values - actual_values.mean()).sum()
    nse = (
        float(1 - np.square(errors).sum() / denominator)
        if actual_values.size > 1 and denominator > 0
        else None
    )
    return {
        "mae": float(np.abs(errors).mean()),
        "rmse": float(np.sqrt(np.square(errors).mean())),
        "nse": nse,
    }


def _build_metric_row(
    station: str,
    horizon: int,
    test: pd.DataFrame,
    predictions: dict[str, np.ndarray],
    target_column: str,
) -> dict[str, object]:
    selected = test.loc[test["station"] == station]
    count = len(selected)
    row: dict[str, object] = {
        "station": station,
        "horizon_days": horizon,
        "test_count": count,
    }
    if count == 0:
        for method in ("persistence", "seasonal_average", "hist_gradient_boosting"):
            row.update({
                f"mae_{method}": None,
                f"rmse_{method}": None,
                f"nse_{method}": None,
            })
        return row

    positions = test.index.get_indexer(selected.index)
    actual = selected[target_column].to_numpy(dtype=float)
    for method, all_predictions in predictions.items():
        metrics = _regression_metrics(actual, all_predictions[positions])
        row.update({
            f"mae_{method}": metrics["mae"],
            f"rmse_{method}": metrics["rmse"],
            f"nse_{method}": metrics["nse"],
        })
    return row


def _macro_summary(metrics: pd.DataFrame) -> pd.DataFrame:
    methods = ("persistence", "seasonal_average", "hist_gradient_boosting")
    rows = []
    for horizon, group in metrics.groupby("horizon_days", sort=True):
        row: dict[str, object] = {
            "horizon_days": int(horizon),
            "test_station_count": int(group["test_count"].gt(0).sum()),
            "test_samples": int(group["test_count"].sum()),
        }
        for method in methods:
            for metric in ("mae", "rmse", "nse"):
                values = group.loc[group["test_count"] > 0, f"{metric}_{method}"].dropna()
                row[f"{metric}_macro_{method}"] = (
                    float(values.mean()) if not values.empty else None
                )
        rows.append(row)
    return pd.DataFrame(rows)


def train_and_evaluate(
    features: pd.DataFrame,
    test_years: int = TEST_YEARS,
) -> dict[str, object]:
    if test_years < 1:
        raise ValueError("test_years must be at least one")
    if features.empty:
        raise ValueError("Feature table is empty")
    latest_feature_date = pd.to_datetime(features["date"]).max()
    test_start = pd.Timestamp(
        year=int(latest_feature_date.year) - test_years + 1,
        month=1,
        day=1,
    )

    horizon_models = {}
    feature_columns_by_horizon = {}
    metric_rows = []
    split_details = {}
    stations = sorted(features["station"].dropna().unique())
    for horizon in HORIZONS:
        target_column = f"target_{horizon}d"
        target_date_column = f"target_date_{horizon}d"
        train, test = split_by_target_date(features, horizon, test_start)
        if train.empty or test.empty:
            raise ValueError(
                f"Horizon {horizon} has no training or test targets at "
                f"split date {test_start.date()}"
            )
        if pd.to_datetime(train[target_date_column]).max() >= pd.to_datetime(
            test[target_date_column]
        ).min():
            raise AssertionError("Training targets overlap the test period")

        predictions = {
            "persistence": test["discharge_today"].to_numpy(dtype=float),
            "seasonal_average": _seasonal_average(
                train,
                test,
                target_column,
                target_date_column,
            ),
        }
        numeric_features = [
            column
            for column in DISCHARGE_FEATURES
            if train[column].nunique(dropna=True) > 1
        ]
        if not numeric_features:
            raise ValueError(
                f"Horizon {horizon} has no varying training features"
            )
        feature_columns_by_horizon[str(horizon)] = [
            "station",
            *numeric_features,
        ]
        model = _build_model(numeric_features)
        model.fit(
            train[["station", *DISCHARGE_FEATURES]],
            train[target_column].astype(float),
        )
        predictions["hist_gradient_boosting"] = model.predict(
            test[["station", *DISCHARGE_FEATURES]]
        )
        for station in stations:
            metric_rows.append(_build_metric_row(
                station,
                horizon,
                test,
                predictions,
                target_column,
            ))
        horizon_models[horizon] = model
        split_details[str(horizon)] = {
            "train_samples": int(len(train)),
            "test_samples": int(len(test)),
            "train_target_start": pd.to_datetime(
                train[target_date_column]
            ).min().date().isoformat(),
            "train_target_end": pd.to_datetime(
                train[target_date_column]
            ).max().date().isoformat(),
            "test_target_start": pd.to_datetime(
                test[target_date_column]
            ).min().date().isoformat(),
            "test_target_end": pd.to_datetime(
                test[target_date_column]
            ).max().date().isoformat(),
        }

    metrics = pd.DataFrame(metric_rows).sort_values(
        ["horizon_days", "station"],
        ignore_index=True,
    )
    summary = _macro_summary(metrics)
    return {
        "models": horizon_models,
        "feature_columns_by_horizon": feature_columns_by_horizon,
        "metrics": metrics,
        "summary": summary,
        "test_start": test_start,
        "split_details": split_details,
    }
