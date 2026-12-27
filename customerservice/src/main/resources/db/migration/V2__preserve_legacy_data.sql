SET @has_legacy = (
    SELECT COUNT(*)
    FROM information_schema.tables
    WHERE table_schema = 'TESTDB'
      AND table_name = 'customer'
);
SET @has_rows = (SELECT COUNT(*) FROM customer);
SET @copy_sql = IF(
    @has_legacy > 0 AND @has_rows = 0,
    'INSERT INTO customer (id, name, email, mobile, password_hash, role)
     SELECT id, name, email, mobile, password_hash, COALESCE(role, ''CUSTOMER'')
     FROM TESTDB.customer',
    'SELECT 1'
);
PREPARE stmt FROM @copy_sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;
