#!/usr/bin/env bash
set -euo pipefail

if [[ $# -ne 11 ]]; then
  echo "Usage: deploy-platform.sh CORE_IMAGE ANALYTICS_IMAGE DB_HOST DB_NAME DB_SECRET_ARN APP_SECRET_ARN SNS_TOPIC_ARN PHOTO_BUCKET FRONTEND_ORIGIN LOG_GROUP AWS_REGION" >&2
  exit 2
fi

CORE_IMAGE=$1
ANALYTICS_IMAGE=$2
DB_HOST=$3
DB_NAME=$4
DB_SECRET_ARN=$5
APP_SECRET_ARN=$6
SNS_TOPIC_ARN=$7
PHOTO_BUCKET=$8
FRONTEND_ORIGIN=$9
LOG_GROUP=${10}
AWS_REGION=${11}
AWS_ACCOUNT_ID=$(aws sts get-caller-identity --query Account --output text)
IMDS_TOKEN=$(curl --fail --silent --show-error --retry 5 --retry-delay 2 \
  -X PUT \
  -H "X-aws-ec2-metadata-token-ttl-seconds: 21600" \
  http://169.254.169.254/latest/api/token)
INSTANCE_ID=$(curl --fail --silent --show-error --retry 5 --retry-delay 2 \
  -H "X-aws-ec2-metadata-token: $IMDS_TOKEN" \
  http://169.254.169.254/latest/meta-data/instance-id)
unset IMDS_TOKEN

DB_SECRET=$(aws secretsmanager get-secret-value \
  --secret-id "$DB_SECRET_ARN" \
  --query SecretString \
  --output text)
DB_USERNAME=$(printf '%s' "$DB_SECRET" | jq -er '.username')
DB_PASSWORD=$(printf '%s' "$DB_SECRET" | jq -er '.password')

APP_SECRET=$(aws secretsmanager get-secret-value \
  --secret-id "$APP_SECRET_ARN" \
  --query SecretString \
  --output text)
JWT_SECRET=$(printf '%s' "$APP_SECRET" | jq -er '.JWT_SECRET')
SES_FROM_EMAIL=$(printf '%s' "$APP_SECRET" | jq -r '.ALERTS_SES_FROM_EMAIL // ""')
SES_TO_EMAIL=$(printf '%s' "$APP_SECRET" | jq -r '.ALERTS_SES_TO_EMAIL // ""')
SNS_SES_ENABLED=$(printf '%s' "$APP_SECRET" | jq -r '.NOTIFICATIONS_SNS_SES_ENABLED // "false"')

if [[ ${#JWT_SECRET} -lt 32 ]]; then
  echo "JWT_SECRET in Secrets Manager must contain at least 32 characters." >&2
  exit 1
fi

if [[ "$SNS_SES_ENABLED" == "true" && ( -z "$SES_FROM_EMAIL" || -z "$SES_TO_EMAIL" ) ]]; then
  echo "SNS/SES is enabled but sender or recipient is missing from app configuration." >&2
  exit 1
fi

DATABASE_URL=$(
  DB_USERNAME="$DB_USERNAME" DB_PASSWORD="$DB_PASSWORD" DB_HOST="$DB_HOST" DB_NAME="$DB_NAME" \
    python3 -c 'import os; from urllib.parse import quote; print("postgresql://{}:{}@{}:5432/{}".format(quote(os.environ["DB_USERNAME"], safe=""), quote(os.environ["DB_PASSWORD"], safe=""), os.environ["DB_HOST"], quote(os.environ["DB_NAME"], safe="")) )'
)

install -d -m 0750 /opt/disaster-intelligence
umask 077
cat > /opt/disaster-intelligence/runtime.env <<EOF
AWS_REGION=$AWS_REGION
AWS_DEFAULT_REGION=$AWS_REGION
AWS_SQS_ENDPOINT=
SPRING_DATASOURCE_URL=jdbc:postgresql://$DB_HOST:5432/$DB_NAME
SPRING_DATASOURCE_USERNAME=$DB_USERNAME
SPRING_DATASOURCE_PASSWORD=$DB_PASSWORD
JWT_SECRET=$JWT_SECRET
ANALYTICS_SERVICE_URL=http://analytics-service:8000
FRONTEND_ALLOWED_ORIGIN=$FRONTEND_ORIGIN
NOTIFICATIONS_SNS_SES_ENABLED=$SNS_SES_ENABLED
NOTIFICATIONS_SNS_SES_ENDPOINT=
ALERTS_SNS_TOPIC_ARN=$SNS_TOPIC_ARN
ALERTS_SES_FROM_EMAIL=$SES_FROM_EMAIL
ALERTS_SES_TO_EMAIL=$SES_TO_EMAIL
DATABASE_URL=$DATABASE_URL
SOS_QUEUE_NAME=sos-reports
SOS_DEAD_LETTER_QUEUE_NAME=sos-reports-dlq
SOS_PHOTO_BUCKET=$PHOTO_BUCKET
EOF
chmod 0600 /opt/disaster-intelligence/runtime.env
unset DB_SECRET APP_SECRET DB_PASSWORD JWT_SECRET DATABASE_URL

for attempt in $(seq 1 60); do
  if timeout 2 bash -c "</dev/tcp/$DB_HOST/5432" 2>/dev/null; then
    break
  fi
  if [[ "$attempt" -eq 60 ]]; then
    echo "RDS did not become reachable within 120 seconds." >&2
    exit 1
  fi
  sleep 2
done

aws ecr get-login-password --region "$AWS_REGION" |
  docker login --username AWS --password-stdin \
    "$AWS_ACCOUNT_ID.dkr.ecr.$AWS_REGION.amazonaws.com"

docker pull "$ANALYTICS_IMAGE"
docker pull "$CORE_IMAGE"

docker network inspect disaster-intelligence >/dev/null 2>&1 ||
  docker network create disaster-intelligence >/dev/null

docker rm --force disaster-analytics disaster-core >/dev/null 2>&1 || true

docker run --detach \
  --name disaster-analytics \
  --network disaster-intelligence \
  --network-alias analytics-service \
  --restart unless-stopped \
  --env-file /opt/disaster-intelligence/runtime.env \
  --log-driver awslogs \
  --log-opt awslogs-region="$AWS_REGION" \
  --log-opt awslogs-group="$LOG_GROUP" \
  --log-opt awslogs-stream="analytics-$INSTANCE_ID" \
  "$ANALYTICS_IMAGE"

docker run --detach \
  --name disaster-core \
  --network disaster-intelligence \
  --restart unless-stopped \
  --publish 8080:8080 \
  --env-file /opt/disaster-intelligence/runtime.env \
  --log-driver awslogs \
  --log-opt awslogs-region="$AWS_REGION" \
  --log-opt awslogs-group="$LOG_GROUP" \
  --log-opt awslogs-stream="core-$INSTANCE_ID" \
  "$CORE_IMAGE"

for attempt in $(seq 1 60); do
  if curl --fail --silent http://127.0.0.1:8080/health >/dev/null; then
    docker image prune --all --force --filter "until=168h" >/dev/null
    echo "Deployment healthy."
    exit 0
  fi
  sleep 5
done

echo "Core service did not pass its health check within 5 minutes." >&2
docker logs --tail 100 disaster-core >&2 || true
exit 1
