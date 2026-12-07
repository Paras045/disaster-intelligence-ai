# Analytics service

FastAPI service for the existing historical river discharge and rainfall API.
Source files remain under `src/`, with datasets in the repository-level
`datasets/raw/` directory.

## Local development

From this directory, create and activate a Python 3.12 virtual environment,
then install the existing analysis and API dependencies:

```powershell
py -3.12 -m venv .venv
.\.venv\Scripts\Activate.ps1
python -m pip install --upgrade pip
python -m pip install -r requirements.txt -r requirements-api.txt
python -m uvicorn src.api:app --reload --host 127.0.0.1 --port 8000
```

The API documentation is at <http://127.0.0.1:8000/docs>. To run the existing
tests from this directory:

```powershell
python -m unittest discover -s tests -v
```

## Container

The Compose setup builds the API using `requirements-api.txt` and mounts the
repository datasets read-only at `/app/datasets/raw`.

## Live environmental feed

The scheduler refreshes all 93 historical river stations every 12 hours by
default; set `LIVE_FEED_INTERVAL_HOURS=24` for one refresh per day. It uses
the latest station coordinates already selected by `/api/stations`, sends
coordinates in batches of 20, and makes sequential requests with a 10-second
timeout, up to three attempts, exponential backoff, and support for
`Retry-After`. No custom predictions are generated.

The adapter uses the free Open-Meteo Archive, Forecast, and Flood APIs:

- Recent daily rainfall is reanalysis (`data_kind=REANALYSIS`), not a direct
  rain-gauge observation.
- The seven-day daily rainfall series is a provider forecast
  (`data_kind=FORECAST`); the dates include today and the next six days.
- River discharge is simulated GloFAS output (`data_kind=SIMULATED_GLOFAS`),
  not a measured station reading. Open-Meteo documents a roughly 5 km grid,
  so the selected river grid cell may not be the station's exact river.
- `source`, `data_kind`, `fetched_at`/`issued_at`, and `is_stale` are returned
  with each value. Missing provider values are stored as SQL `NULL` and marked
  stale; the service does not interpolate or fill gaps.

`GET /live/stations/{station_id}` returns the latest daily model/reanalysis
rainfall and simulated discharge, the latest available values when the latest
day is missing, the seven-day rainfall forecast, source/type labels, data age,
and stale indicators. Station IDs are the station names returned by
`GET /api/stations`. The live tables are created idempotently from
`src/live_feed/schema.sql`. `live_station_mappings` stores a source-specific
provider station ID and coordinates; Open-Meteo is coordinate-based, so its
provider ID is null. A later measured provider can add mappings and use the
existing `source` and `data_kind` text columns without changing the table
schema.

Set `DATABASE_URL` to the PostgreSQL connection string. The container default
targets the Compose `database` service; when running on the host, use
`postgresql://disaster:localdev@localhost:5432/disaster_intelligence`.
`LIVE_FEED_SCHEDULER_ENABLED=false` disables scheduled requests, and
`LIVE_FEED_BATCH_SIZE`, `LIVE_FEED_TIMEOUT_SECONDS`,
`LIVE_FEED_MAX_ATTEMPTS`, and `LIVE_FEED_BACKOFF_SECONDS` can adjust the
bounded request behavior.

### Provider terms, attribution, and data provenance

Open-Meteo's free API is for **non-commercial use**. Its published limits are
10,000 calls per day, 5,000 per hour, and 600 per minute, applied by IP address
and application. With 93 stations, batches of 20, three endpoints per batch,
and one or two daily refreshes, the normal load is at most 30 calls per day
(at most 90 if every request uses all three attempts). Requests are sequential,
and 429 responses honor the provider's `Retry-After` header.

Open-Meteo data requires attribution under CC BY 4.0. The UI displays
“Weather data by Open-Meteo.com (CC BY 4.0)”; see the
[Open-Meteo terms](https://open-meteo.com/en/terms),
[data licence](https://open-meteo.com/en/licence),
[weather forecast documentation](https://open-meteo.com/en/docs),
[historical weather documentation](https://open-meteo.com/en/docs/historical-weather-api),
and [Flood API documentation](https://open-meteo.com/en/docs/flood-api).

The Phase 1 historical rainfall/discharge datasets and live Open-Meteo values
come from different sources and may have different bias. Any forecasting
model must be trained and evaluated using the same source it will use at
prediction time, or the source difference must be calibrated and documented.

## Experimental river discharge forecasting

The experimental forecasting pipeline predicts **river discharge values**
one to seven days ahead. It does not predict flood occurrence or issue
warnings. From this directory, install `requirements.txt` and
`requirements-api.txt`, ensure PostgreSQL is available through `DATABASE_URL`,
then run:

```powershell
python -m src.forecasting.train
```

The pipeline uses `maharashtra_river_discharge.csv` and
`RFone_imd_rf_1x1_2024.nc`. It maps each station to the nearest rainfall grid
cell center using haversine distance. The supplied rainfall file covers 2024
only; dates outside that coverage and missing grid values stay missing rather
than being treated as zero. Duplicate station-day discharge values are
aggregated by their median.

Features use observed discharge lags (1, 2, 3, and 7 days), rainfall sums for
the preceding completed 1, 3, and 7 days, day of year, and station identity.
Targets are exact calendar days +1 through +7. Training uses the early years
and holds out the latest five calendar years by **target date**; random
splitting is not used. Each horizon's HistGradientBoosting model is compared
against persistence and a same-station seasonal average (with station/global
average fallbacks if a station has no training data for that day of year). The
evaluation includes MAE, RMSE, and NSE per station and horizon.

Generated files are stored in `models/`: versioned `.joblib` model artifact,
`metadata.json`, per-station/per-horizon metric tables in CSV and Markdown,
and `MODEL_CARD.md`. The training command also creates/upserts the PostgreSQL
`model_registry` table. Use
`python -m src.forecasting.train --skip-registry` to train and save artifacts
without a database connection. The model card reports baseline comparisons
and weak station/horizon cases; these experimental results are not validated
operational forecasts.

Run the forecasting feature tests with the existing service test command:

```powershell
python -m unittest discover -s tests -v
```

### Serving experimental discharge forecasts

`POST /predict/stations/{station_id}` loads the saved versioned model, the
latest simulated GloFAS discharge and recent rainfall/discharge rows from the
live tables, and station P90/P95 thresholds computed from the deduplicated
historical discharge records. Thresholds are stored in the
`station_discharge_thresholds` table. The first request for a station with no
stored threshold computes and persists thresholds for all stations.

The endpoint returns seven station discharge estimates, a version/training
date, current-input age, and a rough error range based on that
station/horizon's held-out historical MAE (with a horizon macro fallback).
This symmetric MAE-based range is only an error hint, not a confidence
interval.
`PREDICTION_MAX_DATA_AGE_SECONDS` controls freshness and defaults to 36 hours.
Missing, explicitly stale, or over-age current discharge returns
`status=insufficient_current_data` and no numerical forecast. Each forecast's
`risk_level` is a **high-flow indicator** only: `HIGH` is above station P95,
`ELEVATED` is above station P90, otherwise `NORMAL`. These labels are not
flood predictions or warnings.

This model was trained on historical manual discharge records, while the
current live discharge input is simulated GloFAS output. The response exposes
that source mismatch and must be treated as an experimental indication, not
as a calibrated observation-based forecast. Although recent rainfall and
provider rainfall forecasts are loaded and returned as context, the saved
model version does not consume rainfall: the historical rainfall file covers
2024 only and has no overlap with this model's training period. Re-training
with rainfall history covering the training years and evaluating its effect
is required before rainfall can become a model input.

The Docker image installs the serving dependencies and includes the versioned
model artifact from `models/`; train the artifact before building if it is
missing.

Example request:

```powershell
Invoke-RestMethod -Method Post `
  -Uri "http://127.0.0.1:8000/predict/stations/Aheri%20%28Gudem%20Bridge%29"
```
