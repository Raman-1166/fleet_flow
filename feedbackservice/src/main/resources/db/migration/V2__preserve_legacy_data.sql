SET @has_legacy = (
    SELECT COUNT(*)
    FROM information_schema.tables
    WHERE table_schema = 'TESTDB'
      AND table_name = 'feedback'
);
SET @has_rows = (SELECT COUNT(*) FROM feedback);
SET @copy_sql = IF(
    @has_legacy > 0 AND @has_rows = 0,
    'INSERT INTO feedback (id, bookingid, customerid, tripid, ratingscore, comments, feedbackdate)
     SELECT id, bookingid, customerid, tripid, ratingscore, comments, feedbackdate
     FROM TESTDB.feedback',
    'SELECT 1'
);
PREPARE stmt FROM @copy_sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;
