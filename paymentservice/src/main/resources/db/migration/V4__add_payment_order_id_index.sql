SET @has_order_idx = (
    SELECT COUNT(*)
    FROM information_schema.statistics
    WHERE table_schema = DATABASE()
      AND table_name = 'payment'
      AND index_name = 'idx_payment_razorpay_order_id'
);
SET @idx_sql = IF(
    @has_order_idx = 0,
    'CREATE INDEX idx_payment_razorpay_order_id ON payment (razorpay_order_id)',
    'SELECT 1'
);
PREPARE stmt FROM @idx_sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;
