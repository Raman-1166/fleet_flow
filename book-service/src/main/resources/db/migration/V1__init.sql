CREATE TABLE IF NOT EXISTS booking (
    id INT NOT NULL AUTO_INCREMENT,
    booking_date DATE DEFAULT NULL,
    customerid INT NOT NULL,
    duration_days INT NOT NULL,
    status VARCHAR(255) DEFAULT NULL,
    total_amount DECIMAL(12,2) DEFAULT NULL,
    vehicleid INT NOT NULL,
    currency VARCHAR(255) DEFAULT 'INR',
    start_date DATE DEFAULT NULL,
    end_date DATE DEFAULT NULL,
    PRIMARY KEY (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE IF NOT EXISTS vehicle_booking_lock (
    vehicle_id INT NOT NULL,
    lock_version INT NOT NULL DEFAULT 0,
    PRIMARY KEY (vehicle_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
