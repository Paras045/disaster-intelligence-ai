# Project Rules

This repository is the "Disaster Intelligence Platform," a final-year portfolio project and a coordination and analysis prototype. It is not a replacement for emergency number 112.

## Project Context

- `frontend`: React, Vite, Tailwind, and Leaflet.
- `analytics-service`: Python, FastAPI, Pandas, Xarray, and pytest.
- `core-service`: Java 17, Spring Boot 3, Spring Security (JWT and roles), Spring Data JPA, Flyway, JUnit, Mockito, and Testcontainers.
- `infra`: Docker Compose, Terraform or scripts, and GitHub Actions.
- Database: PostgreSQL with PostGIS.
- AWS targets: RDS, EC2 (Docker), SQS, SNS, SES, S3, CloudFront, and CloudWatch.
- Use LocalStack locally.

## Project Description and Continuation Context

This is a final-year portfolio project for exploring historical Maharashtra
river discharge and India Meteorological Department rainfall data. It is a
coordination and analysis prototype, not a live monitoring, forecasting, or
emergency-warning service, and it is not a replacement for emergency number
112.

Use the current branch `feature/shared-trigger-public-pages` for the active
work. Before editing, inspect the working tree and diffs. Preserve existing
uncommitted work, verify reported completed work rather than recreating it,
and change only what the current task requests.

The following work was reported complete before this continuation; verify it
before changing it:

- Analytics shared triggers, drought calculations, district aggregation, and
  trigger tests in `analytics-service/src/triggers.py`, `drought.py`,
  `districts.py`, and `tests/test_triggers.py`.
- Core trigger history/evaluation, alert API, public check-in lookup, staff
  account creation, disabled public registration, dev-only staff seeding,
  public API rate limits, and Flyway migrations V5 and V6.
- `DATA_SOURCES.md`, `TRIGGERS.md`, the Maharashtra district GeoJSON, and
  `data/district_display_names.json`.

## Product and Data Decisions

- Flood and drought use the same levels: `NONE`, `TRIGGER_1` (watch),
  `TRIGGER_2` (warning), `TRIGGER_3` (severe), and `INSUFFICIENT_DATA`.
- Flood wording: “high-flow trigger, model-based advisory, not a flood
  warning.” Drought wording: “drought trigger, indicator only, not an
  official drought declaration.” These are coordination indicators, not
  official warnings or declarations.
- Flood discharge thresholds are station-specific historical P90, P95, and
  P99. The heavy-rain threshold for TRIGGER_3 is inclusive at 64.5 mm per 24
  hours and is configured as `heavy_rain_mm_24h`.
- Drought areas are districts. SPI requires at least 30 years of comparable
  data and seasonal rainfall deficit requires at least 10 complete prior
  years; otherwise return `INSUFFICIENT_DATA`. Never infer or fill missing
  observations. Report the years of data used.
- District boundaries use the 2021 geoBoundaries India ADM2 data filtered to
  Maharashtra. Preserve the source `shapeID` as the stable key. The 2011
  India ADM1 Maharashtra boundary is only an auxiliary filter. Attribute the
  ADM2 source under ODbL 1.0 and the ADM1 source under CC BY 2.5 India in the
  README, `DATA_SOURCES.md`, and app footer.
- Display aliases come from `data/district_display_names.json`. For renamed
  districts, show the display name and the 2021 source name in parentheses;
  mark explanations as needing verification against official notifications.
- Check-in lookup must match the submitted name and phone or reference and
  phone exactly. A missing record and a phone mismatch must have the same
  response. Apply strict rate limits and use hashed phone values in stored
  lookup data; do not persist plaintext phone numbers for lookup auditing.
  Lookup responses contain only a yes/no result, associated shelter name when
  recorded, and check-in time; never echo the phone or lookup reference.
- There is no citizen login or sign-up. Public users use public app features
  without an account. Only `COMMAND_ADMIN`, `RESCUE_TEAM`, and
  `SHELTER_MANAGER` staff roles log in. Anonymous SOS reports remain allowed,
  require a contact phone number, and are marked unverified.
- Public registration stays disabled. Staff accounts are created by a
  command administrator; development seed accounts are restricted to the
  `dev` profile.
- Clearly label simulated, modelled, and reanalysis data in code and the UI.
  Never invent observations or present model output as an official warning.

## Rules for Every Task

1. Work on one feature at a time and implement exactly what is requested. Do not add extra features.
2. Never invent data or fake results. If something is simulated, label it "simulated" in code and in the UI.
3. Write tests for every feature and run them before reporting completion.
4. Keep code simple and readable. Add short comments explaining why when the reasoning is non-obvious.
5. At the end of each task, report the files changed, how to run the feature, and a plain-English explanation of how it works.
6. This is a coordination and analysis prototype, not a replacement for emergency number 112.

## Git Workflow

1. Work on a feature branch named `feature/<short-task-name>`. Never commit directly to `main`.
2. After each task is finished and all applicable tests, lint, and build checks pass, make a commit with a clear message using `feat: <what changed>`, `fix:`, `test:`, `docs:`, or `chore:` as appropriate.
3. Push the feature branch to GitHub after committing. Never force-push or rewrite history.
4. If tests fail, do not commit. Fix the problem first, or report what is failing.
5. Never commit secrets, including `.env` files, API keys, AWS credentials, passwords, tokens, and private keys. Maintain a `.gitignore` that excludes `.env`, `node_modules`, `target/`, `__pycache__/`, virtual environments, build outputs, and large data files. Commit `.env.example` only with placeholder values.
6. Before each commit, run `git status`, check that no secret or generated file is staged, and list the files being committed in the task summary.
7. After pushing, report the branch name and commit hash so a pull request can be opened.
