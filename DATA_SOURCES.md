# Data sources and attribution

## Maharashtra district boundaries

- **Source:** geoBoundaries, gbOpen India ADM2 GeoJSON
  (<https://www.geoboundaries.org/>; API metadata is embedded in
  `datasets/boundaries/maharashtra-districts.geojson`).
- **Boundary year:** 2021 snapshot.
- **Licence:** Open Data Commons Open Database License (ODbL) 1.0.
- **Scope:** Maharashtra-filtered district features only; the committed file
  contains 36 features. Each original feature's properties and geometry are
  retained. `shapeID` is the stable key used by the application.
- **Filter geometry:** geoBoundaries India ADM1 Maharashtra geometry, a 2011
  snapshot under CC BY 2.5 India, is used only to select ADM2 districts. ADM1
  properties are not copied into the district records.
- **Display names:** source feature properties are not rewritten. Seven
  display aliases are applied at load time from
  `data/district_display_names.json`; where an alias is used, the UI shows the
  display name followed by the 2021 source name in parentheses. The alias
  explanations must be verified against the relevant official Maharashtra
  government notifications; no rename dates are asserted here.

District boundaries are a 2021 snapshot and may not reflect later
administrative changes. Regenerate the filtered file with
`python scripts/fetch_district_boundaries.py`; the script validates the
expected count, year, and licence before writing the file.

## Environmental data

- Historical Maharashtra river discharge:
  `datasets/raw/maharashtra_river_discharge.csv`. The API treats these as
  historical observations, not live station measurements.
- Historical rainfall:
  `datasets/raw/RFone_imd_rf_1x1_2024.nc`. The dataset covers 2024 only and
  is insufficient for the configured drought baselines.
- Live/recent rainfall forecasts and simulated discharge: Open-Meteo Archive,
  Forecast, and Flood APIs. These values have distinct source and
  `data_kind` labels; simulated GloFAS discharge is not a measured river
  reading. The Open-Meteo free API is for non-commercial use and data
  attribution is under CC BY 4.0. See
  <https://open-meteo.com/en/terms> and
  <https://open-meteo.com/en/licence>.
- Map tiles: OpenStreetMap contributors; tiles are subject to the
  OpenStreetMap tile usage policy.

The application labels simulated and model-based values and does not fill
missing data with invented observations.
