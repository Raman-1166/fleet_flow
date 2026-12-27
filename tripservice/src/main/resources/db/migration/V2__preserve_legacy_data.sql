SET @has_legacy = (
    SELECT COUNT(*)
    FROM information_schema.tables
    WHERE table_schema = 'TESTDB'
      AND table_name = 'trip'
);
SET @has_rows = (SELECT COUNT(*) FROM trip);
SET @copy_sql = IF(
    @has_legacy > 0 AND @has_rows = 0,
    'INSERT INTO trip (id, title, route_details, vehicleid, driverid, duedate)
     SELECT id, title, route_details, vehicleid, driverid, duedate
     FROM TESTDB.trip',
    'SELECT 1'
);
PREPARE stmt FROM @copy_sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;
