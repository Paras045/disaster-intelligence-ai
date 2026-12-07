# River discharge forecasting model card

## Purpose and status

This experimental model forecasts station discharge values one to seven days
ahead. It does **not** predict floods, issue warnings, or replace emergency
services. The model is not a validated operational forecasting system.

## Data and feature construction

- Discharge: `datasets/raw/maharashtra_river_discharge.csv`, 2001-01-01 to
  2025-12-31; same-station, same-calendar-day duplicate
  observations are combined by their median.
- Rainfall: `datasets/raw/RFone_imd_rf_1x1_2024.nc`, 2024-01-01 to
  2024-12-31. Each station uses its nearest grid-cell center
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
2021-01-01 train the models; target dates on or after that date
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

| horizon_days | test_station_count | test_samples | mae_macro_persistence | rmse_macro_persistence | nse_macro_persistence | mae_macro_seasonal_average | rmse_macro_seasonal_average | nse_macro_seasonal_average | mae_macro_hist_gradient_boosting | rmse_macro_hist_gradient_boosting | nse_macro_hist_gradient_boosting |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| 1 | 78 | 80294 | 650.503 | 5234.856 | 0.274 | 507.433 | 4060.330 | -4.462 | 391.288 | 3861.314 | 0.276 |
| 2 | 78 | 79960 | 509.920 | 4793.386 | -0.023 | 534.834 | 4174.164 | -4.849 | 453.443 | 4032.210 | -0.002 |
| 3 | 78 | 79551 | 265.422 | 2875.106 | -435.567 | 267.762 | 2025.900 | -4.427 | 203.014 | 1919.567 | -0.318 |
| 4 | 78 | 79346 | 547.500 | 4553.828 | -347.240 | 262.232 | 1429.141 | -3.512 | 204.329 | 1329.100 | -0.179 |
| 5 | 78 | 79058 | 565.367 | 4746.861 | -234.657 | 283.666 | 2207.452 | -3.826 | 227.626 | 2110.748 | -0.258 |
| 6 | 78 | 78751 | 573.657 | 4780.015 | -236.867 | 284.807 | 2197.336 | -4.014 | 235.100 | 2109.286 | -0.440 |
| 7 | 78 | 80639 | 806.600 | 5578.297 | -285.448 | 526.957 | 4016.468 | -4.566 | 482.795 | 3941.418 | -0.637 |

HistGradientBoosting has lower MAE than persistence in 203 of
546 comparable station-horizon pairs, and lower MAE than the
seasonal average in 348 of 546 pairs. It does not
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

- Markhandadeo, +1 day(s): model MAE 781.663; persistence 491.756; seasonal 2281.792 (n=417).
- Aheri (Gudem Bridge), +1 day(s): model MAE 869.686; persistence 648.571; seasonal 2013.436 (n=1107).
- Kopergaon, +3 day(s): model MAE 220.400; persistence 76.716; seasonal 206.824 (n=1076).
- Kopergaon, +1 day(s): model MAE 188.506; persistence 47.648; seasonal 218.204 (n=1084).
- Markhandadeo, +2 day(s): model MAE 888.719; persistence 762.968; seasonal 2222.844 (n=416).

## Artifact

- Version: `1.0.0`
- Training date: `2026-12-07`
- Artifact: `models/river_discharge_hist_gradient_boosting_v1.0.0.joblib`
- Registry table: PostgreSQL `model_registry`
