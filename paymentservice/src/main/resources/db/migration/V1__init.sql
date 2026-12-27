CREATE TABLE IF NOT EXISTS payment (
    id INT NOT NULL AUTO_INCREMENT,
    amount DECIMAL(12,2) DEFAULT NULL,
    bookingid INT NOT NULL,
    customerid INT NOT NULL,
    payment_date DATE DEFAULT NULL,
    status VARCHAR(255) DEFAULT NULL,
    currency VARCHAR(255) DEFAULT 'INR',
    razorpay_order_id VARCHAR(255) DEFAULT NULL,
    razorpay_payment_id VARCHAR(255) DEFAULT NULL,
    razorpay_refund_id VARCHAR(255) DEFAULT NULL,
    razorpay_signature VARCHAR(255) DEFAULT NULL,
    refund_status VARCHAR(255) DEFAULT NULL,
    PRIMARY KEY (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
