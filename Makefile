COMPOSE = docker compose -f infra/docker-compose.yml

.PHONY: up down logs test-analytics test-core

up:
	$(COMPOSE) up --build

down:
	$(COMPOSE) down

logs:
	$(COMPOSE) logs -f

test-analytics:
	cd analytics-service && python -m unittest discover -s tests -v

test-core:
	cd core-service && mvn test
