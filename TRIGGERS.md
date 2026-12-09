# Flood and drought triggers

The analytics API uses one shared classification everywhere:

| Level | Label | Colour |
| --- | --- | --- |
| `NONE` | None | `#64748b` |
| `TRIGGER_1` | Trigger 1 · Watch | `#eab308` |
| `TRIGGER_2` | Trigger 2 · Warning | `#f97316` |
| `TRIGGER_3` | Trigger 3 · Severe | `#dc2626` |
| `INSUFFICIENT_DATA` | Insufficient data | `#94a3b8` |

Threshold comparisons are strict (`>`/`<`) except the heavy-rain threshold,
which is inclusive (`>=`). A missing or stale required input produces
`INSUFFICIENT_DATA`; it is never converted to `NONE`.

## Flood trigger

Discharge thresholds are station-specific historical P90, P95, and P99 values.
The evaluation window is the next three forecast days:

- `TRIGGER_1`: discharge is above P90 on any of the three days.
- `TRIGGER_2`: discharge is above P95 on any day, or above P90 on all three
  consecutive days.
- `TRIGGER_3`: discharge is above P99 on any day, or above P95 on all three
  consecutive days together with at least one area rainfall forecast of
  **64.5 mm or more in 24 hours**.

The 64.5 mm value is the lower threshold of the India Meteorological
Department's heavy-rainfall category. It is a prototype configuration value,
not an official alert threshold. Configure it with
`FLOOD_HEAVY_RAIN_MM_24H`. The discharge quantiles are configured with
`FLOOD_P90_QUANTILE`, `FLOOD_P95_QUANTILE`, and `FLOOD_P99_QUANTILE`.

API label: **“high-flow trigger, model-based advisory, not a flood warning”**.
The discharge model is experimental and trained on historical manual
discharge data while its latest input may be simulated GloFAS output. It does
not predict flood occurrence.

## Drought trigger

Drought calculations run for each Maharashtra district and for each station,
using the district rainfall series for the station's district. District
rainfall is the daily mean of grid cells whose **centres fall inside** the
district; a day is missing if any selected cell is missing.

- `TRIGGER_1`: SPI is below -1 **or** seasonal rainfall deficit is above 25%.
- `TRIGGER_2`: SPI is below -1.5 **or** deficit is above 40%, together with a
  dry spell longer than 14 days **or** station discharge below its seasonal
  P10.
- `TRIGGER_3`: SPI is below -2 **or** deficit is above 50%, together with
  station discharge below its seasonal P10 **and** a dry spell longer than
  21 days.

SPI is a three-month gamma-distribution standardization for the latest
available calendar window. It requires at least 30 years of complete,
comparable windows for that district. Seasonal deficit requires at least ten
complete prior years for the configured season. Station seasonal P10 requires
at least ten years of discharge history. A district is below seasonal P10
when at least one mapped station with sufficient fresh data is below its own
P10; a negative result requires fresh, sufficient data for every mapped
station in that district.

Configure these values with `DROUGHT_SPI_MINIMUM_YEARS`,
`DROUGHT_DEFICIT_MINIMUM_YEARS`, `DROUGHT_STATION_LOW_FLOW_MINIMUM_YEARS`,
`DROUGHT_SPI_WINDOW_MONTHS`, `DROUGHT_SEASON_START_MONTH`,
`DROUGHT_SEASON_END_MONTH`, and `DROUGHT_DRY_DAY_RAINFALL_MM`.
`TRIGGER_MAX_DATA_AGE_SECONDS` applies to source freshness.

API label: **“drought trigger, indicator only, not an official drought
declaration”**. The current rainfall dataset contains 2024 data only, so it
does not meet the configured historical baselines and should return
`INSUFFICIENT_DATA` rather than a drought classification.

## Alert transitions and limits

Core service stores each computed station/district trigger in
`trigger_history`. An alert is created or changed only when a valid trigger
level changes. Escalation creates a new alert; de-escalation updates the
active alert, and `NONE` clears it. `INSUFFICIENT_DATA` is recorded in history
but does not create, clear, or downgrade an alert. `TRIGGER_2` and `TRIGGER_3`
are sent through the configured notification service; local development uses
the logging implementation.

These are coordination indicators for a portfolio prototype. They are not
official flood warnings, drought declarations, or emergency instructions.
