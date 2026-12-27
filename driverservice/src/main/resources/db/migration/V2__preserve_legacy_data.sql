SET @has_legacy = (
    SELECT COUNT(*)
    FROM information_schema.tables
    WHERE table_schema = 'TESTDB'
      AND table_name = 'driver'
);
SET @has_rows = (SELECT COUNT(*) FROM driver);
SET @copy_sql = IF(
    @has_legacy > 0 AND @has_rows = 0,
    'INSERT INTO driver (id, name, email, license_number, specialization)
     SELECT id, name, email, CAST(license_number AS CHAR), specialization
     FROM TESTDB.driver',
    'SELECT 1'
);
PREPARE stmt FROM @copy_sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;
