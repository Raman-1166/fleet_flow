#!/bin/bash
set -euo pipefail

# Provision per-service databases and grant privileges to non-root app user if configured.
mysql -uroot -p"${MYSQL_ROOT_PASSWORD}" <<-EOSQL
  CREATE DATABASE IF NOT EXISTS \`${CUSTOMER_DB_NAME:-customer_db}\`;
  CREATE DATABASE IF NOT EXISTS \`${VEHICLE_DB_NAME:-vehicle_db}\`;
  CREATE DATABASE IF NOT EXISTS \`${DRIVER_DB_NAME:-driver_db}\`;
  CREATE DATABASE IF NOT EXISTS \`${BOOKING_DB_NAME:-booking_db}\`;
  CREATE DATABASE IF NOT EXISTS \`${PAYMENT_DB_NAME:-payment_db}\`;
  CREATE DATABASE IF NOT EXISTS \`${TRIP_DB_NAME:-trip_db}\`;
  CREATE DATABASE IF NOT EXISTS \`${FEEDBACK_DB_NAME:-feedback_db}\`;
EOSQL

if [ -n "${DB_USERNAME:-}" ] && [ "${DB_USERNAME}" != "root" ]; then
  mysql -uroot -p"${MYSQL_ROOT_PASSWORD}" <<-EOSQL
    CREATE USER IF NOT EXISTS '${DB_USERNAME}'@'%' IDENTIFIED BY '${DB_PASSWORD}';
    GRANT ALL PRIVILEGES ON \`${CUSTOMER_DB_NAME:-customer_db}\`.* TO '${DB_USERNAME}'@'%';
    GRANT ALL PRIVILEGES ON \`${VEHICLE_DB_NAME:-vehicle_db}\`.* TO '${DB_USERNAME}'@'%';
    GRANT ALL PRIVILEGES ON \`${DRIVER_DB_NAME:-driver_db}\`.* TO '${DB_USERNAME}'@'%';
    GRANT ALL PRIVILEGES ON \`${BOOKING_DB_NAME:-booking_db}\`.* TO '${DB_USERNAME}'@'%';
    GRANT ALL PRIVILEGES ON \`${PAYMENT_DB_NAME:-payment_db}\`.* TO '${DB_USERNAME}'@'%';
    GRANT ALL PRIVILEGES ON \`${TRIP_DB_NAME:-trip_db}\`.* TO '${DB_USERNAME}'@'%';
    GRANT ALL PRIVILEGES ON \`${FEEDBACK_DB_NAME:-feedback_db}\`.* TO '${DB_USERNAME}'@'%';
    FLUSH PRIVILEGES;
EOSQL
fi
