CREATE TABLE IF NOT EXISTS processed_event (
    event_id VARCHAR(100) NOT NULL,
    event_type VARCHAR(64) NOT NULL,
    booking_id INT NOT NULL,
    processed_at DATETIME(6) NOT NULL,
    PRIMARY KEY (event_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

