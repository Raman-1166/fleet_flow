#!/usr/bin/env bash
set -euo pipefail

# ==============================================================================
# FleetFlow Demo Seed Script (Linux / macOS / WSL / Git Bash)
#
# Usage:
#   export DEMO_ADMIN_PASSWORD='<your-admin-password>'
#   export DEMO_CUSTOMER_PASSWORD='<your-customer-password>'
#   bash scripts/seed-demo.sh
# ==============================================================================

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPO_ROOT="$(cd "${SCRIPT_DIR}/.." && pwd)"
SQL_FILE="${SCRIPT_DIR}/seed-demo.sql"
BCRYPT_JAVA="${SCRIPT_DIR}/BcryptHash.java"
BACKUP_DIR="${REPO_ROOT}/backups"
TIMESTAMP="$(date +%Y%m%d-%H%M%S)"
BACKUP_FILE="${BACKUP_DIR}/fleetflow-backup-${TIMESTAMP}.sql"

MYSQL_CONTAINER="vehicle-rental-mysql"
KAFKA_CONTAINER="vehicle-rental-kafka"
BACKEND_CONTAINERS=(
  vehicle-rental-customer
  vehicle-rental-vehicle
  vehicle-rental-driver
  vehicle-rental-booking
  vehicle-rental-payment
  vehicle-rental-trip
  vehicle-rental-feedback
)
DATABASES="customer_db vehicle_db driver_db booking_db payment_db trip_db feedback_db"
TEMP_CONTAINER=""
TEMP_SEED_HOST=""
CONTAINER_DUMP_PATH="/tmp/fleetflow-backup-${TIMESTAMP}.sql"
TEMP_SEED_CONTAINER="/tmp/fleetflow-seed-${TIMESTAMP}.sql"

cleanup() {
  if [[ -n "${TEMP_SEED_HOST}" && -f "${TEMP_SEED_HOST}" ]]; then
    rm -f "${TEMP_SEED_HOST}" || true
  fi
  docker exec "${MYSQL_CONTAINER}" rm -f "${CONTAINER_DUMP_PATH}" "${TEMP_SEED_CONTAINER}" >/dev/null 2>&1 || true
  if [[ -n "${TEMP_CONTAINER}" ]]; then
    docker rm -f "${TEMP_CONTAINER}" >/dev/null 2>&1 || true
  fi
}
trap cleanup EXIT

is_local_host() {
  [[ "$1" == "mysql" || "$1" == "localhost" || "$1" == "127.0.0.1" ]]
}

mysql_query() {
  local container="$1"
  local sql="$2"
  printf '%s\n' "${sql}" | docker exec -i "${container}" sh -c 'mysql -uroot -p"$MYSQL_ROOT_PASSWORD" -N -B' 2>/dev/null
}

get_kafka_total_lag() {
  local out
  out="$(docker exec "${KAFKA_CONTAINER}" /opt/kafka/bin/kafka-consumer-groups.sh \
    --bootstrap-server 127.0.0.1:29092 --group payment-service-group --describe 2>&1)"
  awk '
    /^payment-service-group[[:space:]]+booking-events[[:space:]]+/ {
      found=1
      if ($6 == "-") { print -1; exit }
      sum += $6
    }
    END { if (!found) print 0; else print sum }
  ' <<< "${out}"
}

generate_bcrypt_hash() {
  local pw="$1"
  if command -v python3 >/dev/null 2>&1 && python3 -c 'import bcrypt' >/dev/null 2>&1; then
    DEMO_PASSWORD_TO_HASH="${pw}" python3 -c '
import os, bcrypt
print(bcrypt.hashpw(os.environ["DEMO_PASSWORD_TO_HASH"].encode(), bcrypt.gensalt(10)).decode(), end="")
'
    return
  fi
  if command -v htpasswd >/dev/null 2>&1; then
    local raw
    raw="$(printf '%s\n' "${pw}" | htpasswd -niBC 10 "" | cut -d: -f2 | tr -d '\r\n')"
    printf '%s' "${raw/\$2y\$/\$2a\$}"
    return
  fi
  local crypto_jar
  crypto_jar="$(find "${HOME}/.m2/repository/org/springframework/security/spring-security-crypto" \
    -name 'spring-security-crypto-*.jar' ! -name '*sources*' ! -name '*javadoc*' 2>/dev/null | sort -V | tail -n1 || true)"
  if [[ -n "${crypto_jar}" && -f "${BCRYPT_JAVA}" ]]; then
    DEMO_PASSWORD_TO_HASH="${pw}" java -cp "${crypto_jar}" "${BCRYPT_JAVA}"
    return
  fi
  echo "ERROR: Install python3-bcrypt, htpasswd, or run mvn dependency:resolve so spring-security-crypto jar exists in ~/.m2." >&2
  exit 1
}

wait_healthy() {
  local name="$1"
  local i
  for i in $(seq 1 40); do
    local st
    st="$(docker inspect "${name}" --format '{{if .State.Health}}{{.State.Health.Status}}{{else}}{{.State.Status}}{{end}}' 2>/dev/null || true)"
    if [[ "${st}" == "healthy" ]]; then
      echo "  [OK] ${name} is healthy"
      return 0
    fi
    sleep 3
  done
  echo "ERROR: Timed out waiting for ${name} to become healthy." >&2
  exit 1
}

# 1. Validate inputs (never print secrets)
[[ -f "${SQL_FILE}" ]] || { echo "Missing ${SQL_FILE}" >&2; exit 1; }
[[ -n "${DEMO_ADMIN_PASSWORD:-}" && ${#DEMO_ADMIN_PASSWORD} -ge 8 ]] || {
  echo "Set DEMO_ADMIN_PASSWORD (at least 8 characters) before running." >&2; exit 1;
}
[[ -n "${DEMO_CUSTOMER_PASSWORD:-}" && ${#DEMO_CUSTOMER_PASSWORD} -ge 8 ]] || {
  echo "Set DEMO_CUSTOMER_PASSWORD (at least 8 characters) before running." >&2; exit 1;
}

# 2. Verify DB_HOST from .env (if present) AND from every backend container
if [[ -f "${REPO_ROOT}/.env" ]]; then
  env_db_host="$(grep -E '^[[:space:]]*DB_HOST=' "${REPO_ROOT}/.env" | tail -n1 | cut -d= -f2- | tr -d ' "\r' || true)"
  if [[ -n "${env_db_host}" ]] && ! is_local_host "${env_db_host}"; then
    echo "SAFETY ABORT: .env DB_HOST='${env_db_host}' is not local." >&2
    exit 1
  fi
fi

echo "Checking DB_HOST on running backend containers..."
for c in "${BACKEND_CONTAINERS[@]}"; do
  db_host="$(docker inspect "${c}" --format '{{range .Config.Env}}{{println .}}{{end}}' | grep '^DB_HOST=' | head -n1 | cut -d= -f2- | tr -d '\r' || true)"
  if [[ -z "${db_host}" ]] || ! is_local_host "${db_host}"; then
    echo "SAFETY ABORT: ${c} DB_HOST='${db_host}' is not local." >&2
    exit 1
  fi
  echo "  [OK] ${c} -> DB_HOST=${db_host}"
done

# 3. Backup inside vehicle-rental-mysql and copy out via docker cp
mkdir -p "${BACKUP_DIR}"
echo "Creating backup inside ${MYSQL_CONTAINER} -> ${BACKUP_FILE} ..."
docker exec "${MYSQL_CONTAINER}" sh -c "mysqldump -uroot -p\"\$MYSQL_ROOT_PASSWORD\" --single-transaction --routines --triggers --databases ${DATABASES} --result-file=${CONTAINER_DUMP_PATH}"
dump_bytes="$(docker exec "${MYSQL_CONTAINER}" sh -c "wc -c < ${CONTAINER_DUMP_PATH}" | tr -d '[:space:]')"
if [[ -z "${dump_bytes}" || "${dump_bytes}" -le 0 ]]; then
  echo "SAFETY ABORT: mysqldump produced an empty dump." >&2
  exit 1
fi
docker cp "${MYSQL_CONTAINER}:${CONTAINER_DUMP_PATH}" "${BACKUP_FILE}"
docker exec "${MYSQL_CONTAINER}" rm -f "${CONTAINER_DUMP_PATH}"
[[ -s "${BACKUP_FILE}" ]] || { echo "SAFETY ABORT: Backup file missing or empty." >&2; exit 1; }
echo "[OK] Backup created: ${BACKUP_FILE}"

# 4. Test restore into temporary MySQL 8 container
TEMP_CONTAINER="fleetflow-restore-test-${TIMESTAMP}"
ephemeral_pw="$(head -c 24 /dev/urandom | base64 | tr -dc 'A-Za-z0-9' | head -c 24)"
echo "Testing backup restore inside temporary container ${TEMP_CONTAINER} ..."
MYSQL_ROOT_PASSWORD="${ephemeral_pw}" docker run -d --name "${TEMP_CONTAINER}" \
  -e MYSQL_ROOT_PASSWORD \
  --entrypoint docker-entrypoint.sh \
  mysql:8.0 \
  --innodb-buffer-pool-size=32M --performance-schema=OFF --max-connections=20 >/dev/null

ready=0
for _ in $(seq 1 45); do
  if docker exec "${TEMP_CONTAINER}" sh -c 'mysqladmin ping -h 127.0.0.1 -uroot -p"$MYSQL_ROOT_PASSWORD" --silent' >/dev/null 2>&1; then
    ready=1
    break
  fi
  sleep 2
done
[[ "${ready}" -eq 1 ]] || { echo "ERROR: Temporary MySQL container did not become ready." >&2; exit 1; }

docker cp "${BACKUP_FILE}" "${TEMP_CONTAINER}:/tmp/restore.sql"
docker exec "${TEMP_CONTAINER}" sh -c 'mysql -uroot -p"$MYSQL_ROOT_PASSWORD" < /tmp/restore.sql'

table_sql="SELECT COUNT(*) FROM information_schema.tables WHERE table_schema IN ('customer_db','vehicle_db','driver_db','booking_db','payment_db','trip_db','feedback_db');"
live_tables="$(mysql_query "${MYSQL_CONTAINER}" "${table_sql}" | tr -d '[:space:]')"
restored_tables="$(mysql_query "${TEMP_CONTAINER}" "${table_sql}" | tr -d '[:space:]')"
if [[ "${live_tables}" != "${restored_tables}" || "${restored_tables}" -lt 17 ]]; then
  echo "ERROR: Restore table mismatch (live=${live_tables}, restored=${restored_tables})." >&2
  exit 1
fi
counts_sql="SELECT CONCAT((SELECT COUNT(*) FROM customer_db.customer), ',', (SELECT COUNT(*) FROM booking_db.booking), ',', (SELECT COUNT(*) FROM payment_db.payment));"
live_counts="$(mysql_query "${MYSQL_CONTAINER}" "${counts_sql}" | tr -d '[:space:]')"
restored_counts="$(mysql_query "${TEMP_CONTAINER}" "${counts_sql}" | tr -d '[:space:]')"
if [[ "${live_counts}" != "${restored_counts}" ]]; then
  echo "ERROR: Restore row-count mismatch (live=${live_counts}, restored=${restored_counts})." >&2
  exit 1
fi
echo "[OK] Restore test passed (tables=${restored_tables}, customer,booking,payment=${restored_counts})"
docker rm -f "${TEMP_CONTAINER}" >/dev/null
TEMP_CONTAINER=""

# 5. Wait for outbox PENDING = 0, then stop book-service FIRST
echo "Waiting for booking_db.outbox_event PENDING rows = 0..."
outbox_ok=0
for _ in $(seq 1 30); do
  pending="$(mysql_query "${MYSQL_CONTAINER}" "SELECT COUNT(*) FROM booking_db.outbox_event WHERE status = 'PENDING';" | tr -d '[:space:]')"
  if [[ "${pending}" == "0" ]]; then
    outbox_ok=1
    break
  fi
  echo "  Waiting... outbox PENDING=${pending}"
  sleep 2
done
[[ "${outbox_ok}" -eq 1 ]] || { echo "SAFETY ABORT: outbox_event still has PENDING rows." >&2; exit 1; }
docker stop vehicle-rental-booking >/dev/null

# 6. Wait for Kafka lag = 0, then stop paymentservice and remaining backend services
echo "Waiting for Kafka payment-service-group lag = 0..."
lag_ok=0
for _ in $(seq 1 30); do
  lag="$(get_kafka_total_lag | tr -d '[:space:]')"
  if [[ "${lag}" == "0" ]]; then
    lag_ok=1
    break
  fi
  echo "  Waiting... Kafka lag=${lag}"
  sleep 2
done
[[ "${lag_ok}" -eq 1 ]] || { echo "SAFETY ABORT: Kafka lag is not 0." >&2; exit 1; }
docker stop vehicle-rental-payment vehicle-rental-customer vehicle-rental-vehicle vehicle-rental-driver vehicle-rental-trip vehicle-rental-feedback >/dev/null

# 7. Generate BCrypt hashes and apply seed-demo.sql
echo "Generating BCrypt password hashes..."
ADMIN_HASH="$(generate_bcrypt_hash "${DEMO_ADMIN_PASSWORD}")"
CUSTOMER_HASH="$(generate_bcrypt_hash "${DEMO_CUSTOMER_PASSWORD}")"
[[ "${ADMIN_HASH}" =~ ^\$2[aby]\$[0-9]{2}\$.{53}$ ]] || { echo "ERROR: Invalid admin BCrypt hash." >&2; exit 1; }
[[ "${CUSTOMER_HASH}" =~ ^\$2[aby]\$[0-9]{2}\$.{53}$ ]] || { echo "ERROR: Invalid customer BCrypt hash." >&2; exit 1; }

TEMP_SEED_HOST="$(mktemp)"
{
  printf "SET @ADMIN_HASH = '%s';\n" "${ADMIN_HASH}"
  printf "SET @CUSTOMER_HASH = '%s';\n" "${CUSTOMER_HASH}"
  cat "${SQL_FILE}"
} > "${TEMP_SEED_HOST}"

docker cp "${TEMP_SEED_HOST}" "${MYSQL_CONTAINER}:${TEMP_SEED_CONTAINER}"
echo "Executing seed-demo.sql..."
docker exec "${MYSQL_CONTAINER}" sh -c "mysql -uroot -p\"\$MYSQL_ROOT_PASSWORD\" -t < ${TEMP_SEED_CONTAINER}"
rm -f "${TEMP_SEED_HOST}"
TEMP_SEED_HOST=""
docker exec "${MYSQL_CONTAINER}" rm -f "${TEMP_SEED_CONTAINER}"

# 8. Restart existing backend containers (docker start, NEVER recreate)
echo "Restarting backend containers (batch 1)..."
docker start vehicle-rental-customer vehicle-rental-vehicle vehicle-rental-driver vehicle-rental-booking >/dev/null
wait_healthy vehicle-rental-customer
wait_healthy vehicle-rental-vehicle
wait_healthy vehicle-rental-driver
wait_healthy vehicle-rental-booking

echo "Restarting backend containers (batch 2)..."
docker start vehicle-rental-payment vehicle-rental-trip vehicle-rental-feedback >/dev/null
wait_healthy vehicle-rental-payment
wait_healthy vehicle-rental-trip
wait_healthy vehicle-rental-feedback

sleep 5
post_lag="$(get_kafka_total_lag | tr -d '[:space:]')"
post_payments="$(mysql_query "${MYSQL_CONTAINER}" "SELECT COUNT(*) FROM payment_db.payment;" | tr -d '[:space:]')"
echo "[OK] Post-start Kafka lag=${post_lag}, payment_db.payment rows=${post_payments} (expected 25)"
echo ""
echo "=== FleetFlow Demo Seed Complete ==="
echo "Backup saved at: ${BACKUP_FILE}"
echo "Restore command:"
echo "  docker cp \"${BACKUP_FILE}\" vehicle-rental-mysql:/tmp/restore.sql"
echo "  docker exec vehicle-rental-mysql sh -c 'mysql -uroot -p\"\$MYSQL_ROOT_PASSWORD\" < /tmp/restore.sql && rm -f /tmp/restore.sql'"
