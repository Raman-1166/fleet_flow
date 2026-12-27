CREATE TABLE IF NOT EXISTS feedback (
    id INT NOT NULL AUTO_INCREMENT,
    bookingid INT NOT NULL,
    customerid INT NOT NULL,
    tripid INT NOT NULL,
    ratingscore INT NOT NULL,
    comments VARCHAR(255) DEFAULT NULL,
    feedbackdate DATE DEFAULT NULL,
    PRIMARY KEY (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
