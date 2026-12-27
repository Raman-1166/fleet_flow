SET @has_legacy = (
    SELECT COUNT(*)
    FROM information_schema.tables
    WHERE table_schema = 'TESTDB'
      AND table_name = 'booking'
);
SET @has_rows = (SELECT COUNT(*) FROM booking);
SET @copy_sql = IF(
    @has_legacy > 0 AND @has_rows = 0,
    'INSERT INTO booking (id, booking_date, customerid, duration_days, status, total_amount, vehicleid, currency, start_date, end_date)
     SELECT id,
            booking_date,
            customerid,
            duration_days,
            status,
            total_amount,
            vehicleid,
            COALESCE(currency, ''INR''),
            COALESCE(start_date, booking_date, CURRENT_DATE()),
            COALESCE(end_date, DATE_ADD(COALESCE(start_date, booking_date, CURRENT_DATE()), INTERVAL GREATEST(1, duration_days) - 1 DAY))
     FROM TESTDB.booking',
    'SELECT 1'
);
PREPARE stmt FROM @copy_sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

INSERT IGNORE INTO vehicle_booking_lock (vehicle_id, lock_version)
SELECT DISTINCT vehicleid, 0 FROM booking WHERE vehicleid > 0;
