FROM python:3.12-slim

WORKDIR /app/analytics-service

COPY analytics-service/requirements-api.txt /app/requirements-api.txt
RUN python -m pip install --no-cache-dir -r /app/requirements-api.txt

COPY analytics-service/src ./src
COPY analytics-service/models ./models
COPY datasets/raw /app/datasets/raw
COPY datasets/boundaries /app/datasets/boundaries
COPY data/district_display_names.json /app/data/district_display_names.json

ENV PYTHONUNBUFFERED=1

EXPOSE 8000

CMD ["uvicorn", "src.api:app", "--host", "0.0.0.0", "--port", "8000"]
