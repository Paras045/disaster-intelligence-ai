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
