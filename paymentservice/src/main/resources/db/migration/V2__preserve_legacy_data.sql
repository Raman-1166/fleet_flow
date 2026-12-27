SET @has_legacy = (
    SELECT COUNT(*)
    FROM information_schema.tables
    WHERE table_schema = 'TESTDB'
      AND table_name = 'payment'
);
SET @has_rows = (SELECT COUNT(*) FROM payment);
SET @copy_sql = IF(
    @has_legacy > 0 AND @has_rows = 0,
    'INSERT INTO payment (id, amount, bookingid, customerid, payment_date, status, currency, razorpay_order_id, razorpay_payment_id, razorpay_refund_id, razorpay_signature, refund_status)
     SELECT id,
            amount,
            bookingid,
            customerid,
            payment_date,
            status,
            COALESCE(currency, ''INR''),
            razorpay_order_id,
            razorpay_payment_id,
            razorpay_refund_id,
            razorpay_signature,
            refund_status
     FROM TESTDB.payment',
    'SELECT 1'
);
PREPARE stmt FROM @copy_sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;
