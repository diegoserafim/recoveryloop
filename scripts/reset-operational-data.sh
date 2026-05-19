#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
SQL_FILE="${ROOT_DIR}/scripts/reset-operational-data.sql"

DB_NAME="${DB_NAME:-recoveryloop}"
DB_USER="${DB_USER:-recoveryloop}"
DB_HOST="${DB_HOST:-localhost}"
DB_PORT="${DB_PORT:-5433}"
CONTAINER_NAME="${CONTAINER_NAME:-recoveryloop-postgres}"

if [[ "${1:-}" != "--yes" ]]; then
  cat <<EOF
This will delete local RecoveryLoop operational data:
- ai_run_logs
- daily_reports
- daily_checkins
- health_metric_samples
- health_data_batches
- health_raw_payload

It will keep tenants, users, patient profiles, notification channels, and report preferences.

Run again with:
  scripts/reset-operational-data.sh --yes
EOF
  exit 1
fi

if docker ps --format '{{.Names}}' | grep -qx "${CONTAINER_NAME}"; then
  docker exec -i "${CONTAINER_NAME}" psql -v ON_ERROR_STOP=1 -U "${DB_USER}" -d "${DB_NAME}" < "${SQL_FILE}"
else
  PGPASSWORD="${DB_PASSWORD:-recoveryloop}" psql \
    -v ON_ERROR_STOP=1 \
    -h "${DB_HOST}" \
    -p "${DB_PORT}" \
    -U "${DB_USER}" \
    -d "${DB_NAME}" \
    -f "${SQL_FILE}"
fi

echo "Operational data reset completed."
