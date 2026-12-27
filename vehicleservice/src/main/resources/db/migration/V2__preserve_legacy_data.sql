SET @has_legacy = (
    SELECT COUNT(*)
    FROM information_schema.tables
    WHERE table_schema = 'TESTDB'
      AND table_name = 'vehicle'
);
SET @has_rows = (SELECT COUNT(*) FROM vehicle);
SET @copy_sql = IF(
    @has_legacy > 0 AND @has_rows = 0,
    'INSERT INTO vehicle (id, vehicle_name, model, type, daily_fee)
     SELECT id, vehicle_name, model, type, COALESCE(daily_fee, 0.00)
     FROM TESTDB.vehicle',
    'SELECT 1'
);
PREPARE stmt FROM @copy_sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;
