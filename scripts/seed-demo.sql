-- ============================================================================
-- FleetFlow Demo Seed Script (MySQL 8.0)
--
-- Requirements:
--   - Session variables @ADMIN_HASH and @CUSTOMER_HASH MUST be set to valid
--     BCrypt hashes ($2a$/$2b$/$2y$) before sourcing this script.
--   - Idempotent: deletes rows only (NEVER drops tables or databases, NEVER
--     touches flyway_schema_history), resets AUTO_INCREMENT = 1, and re-inserts
--     connected realistic Indian demo data with dates relative to CURDATE().
--   - Not a Flyway migration. Intended strictly for LOCAL Docker MySQL.
-- ============================================================================

-- Fail loudly if BCrypt hash session variables are missing or invalid.
DELIMITER $$
DROP PROCEDURE IF EXISTS customer_db._validate_seed_hashes$$
CREATE PROCEDURE customer_db._validate_seed_hashes()
BEGIN
    IF @ADMIN_HASH IS NULL OR @ADMIN_HASH NOT REGEXP '^\\$2[aby]\\$[0-9]{2}\\$.{53}$' THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Invalid or missing @ADMIN_HASH (expected BCrypt hash)';
    END IF;
    IF @CUSTOMER_HASH IS NULL OR @CUSTOMER_HASH NOT REGEXP '^\\$2[aby]\\$[0-9]{2}\\$.{53}$' THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Invalid or missing @CUSTOMER_HASH (expected BCrypt hash)';
    END IF;
END$$
DELIMITER ;
CALL customer_db._validate_seed_hashes();
DROP PROCEDURE IF EXISTS customer_db._validate_seed_hashes;

SET FOREIGN_KEY_CHECKS = 0;

-- ----------------------------------------------------------------------------
-- 1. CLEAR ALL DATA TABLES (never touch flyway_schema_history) & RESET IDs
-- ----------------------------------------------------------------------------
DELETE FROM feedback_db.feedback;
ALTER TABLE feedback_db.feedback AUTO_INCREMENT = 1;

DELETE FROM trip_db.trip;
ALTER TABLE trip_db.trip AUTO_INCREMENT = 1;

DELETE FROM payment_db.processed_event;
DELETE FROM payment_db.payment;
ALTER TABLE payment_db.payment AUTO_INCREMENT = 1;

DELETE FROM booking_db.outbox_event;
ALTER TABLE booking_db.outbox_event AUTO_INCREMENT = 1;

DELETE FROM booking_db.vehicle_booking_lock;

DELETE FROM booking_db.booking;
ALTER TABLE booking_db.booking AUTO_INCREMENT = 1;

DELETE FROM driver_db.driver;
ALTER TABLE driver_db.driver AUTO_INCREMENT = 1;

DELETE FROM vehicle_db.vehicle;
ALTER TABLE vehicle_db.vehicle AUTO_INCREMENT = 1;

DELETE FROM customer_db.customer;
ALTER TABLE customer_db.customer AUTO_INCREMENT = 1;

SET FOREIGN_KEY_CHECKS = 1;

-- ----------------------------------------------------------------------------
-- 2. CUSTOMERS (1 ADMIN + 10 CUSTOMERS, Indian names, @example.com)
--    customer1@example.com (id=2) is the main demo customer.
-- ----------------------------------------------------------------------------
INSERT INTO customer_db.customer (id, name, email, mobile, password_hash, role) VALUES
    (1,  'System Admin',     'admin@example.com',           '9999999999', @ADMIN_HASH,    'ADMIN'),
    (2,  'Aarav Sharma',     'customer1@example.com',       '9826011001', @CUSTOMER_HASH, 'CUSTOMER'),
    (3,  'Priya Patel',      'priya.patel@example.com',     '9826011002', @CUSTOMER_HASH, 'CUSTOMER'),
    (4,  'Rohan Verma',      'rohan.verma@example.com',     '9826011003', @CUSTOMER_HASH, 'CUSTOMER'),
    (5,  'Ananya Deshmukh',  'ananya.deshmukh@example.com', '9826011004', @CUSTOMER_HASH, 'CUSTOMER'),
    (6,  'Vikram Joshi',     'vikram.joshi@example.com',    '9826011005', @CUSTOMER_HASH, 'CUSTOMER'),
    (7,  'Neha Kulkarni',    'neha.kulkarni@example.com',   '9826011006', @CUSTOMER_HASH, 'CUSTOMER'),
    (8,  'Siddharth Nair',   'siddharth.nair@example.com',  '9826011007', @CUSTOMER_HASH, 'CUSTOMER'),
    (9,  'Kavya Iyer',       'kavya.iyer@example.com',      '9826011008', @CUSTOMER_HASH, 'CUSTOMER'),
    (10, 'Aditya Gupta',     'aditya.gupta@example.com',    '9826011009', @CUSTOMER_HASH, 'CUSTOMER'),
    (11, 'Meera Choudhary',  'meera.choudhary@example.com', '9826011010', @CUSTOMER_HASH, 'CUSTOMER');

-- ----------------------------------------------------------------------------
-- 3. VEHICLES (12 mixed-type vehicles with realistic INR daily fees)
-- ----------------------------------------------------------------------------
INSERT INTO vehicle_db.vehicle (id, vehicle_name, model, type, daily_fee) VALUES
    (1,  'Maruti Swift Dzire',     'ZXi+ 2025',            'Sedan',     1800.00),
    (2,  'Hyundai i20',            'Asta (O) 2024',        'Hatchback', 1400.00),
    (3,  'Toyota Innova Crysta',   '2.4 VX 2025',          'MUV',       3200.00),
    (4,  'Mahindra XUV700',        'AX7 Diesel 2025',      'SUV',       3600.00),
    (5,  'Tata Nexon EV',          'Empowered+ LR 2025',   'EV',        2600.00),
    (6,  'Honda City',             'ZX CVT 2024',          'Sedan',     2200.00),
    (7,  'Mercedes-Benz E-Class',  'E 220d LWB 2025',      'Luxury',    6500.00),
    (8,  'Maruti Ertiga',          'ZXi+ CNG 2024',        'MUV',       2400.00),
    (9,  'Hyundai Creta',          'SX (O) Turbo 2025',    'SUV',       2800.00),
    (10, 'Tata Tiago EV',          'XZ+ Tech Lux 2024',    'EV',        1600.00),
    (11, 'BMW 5 Series',           '530Li M Sport 2025',   'Luxury',    7200.00),
    (12, 'Maruti Baleno',          'Alpha AGS 2024',       'Hatchback', 1500.00);

-- Initialize pessimistic booking lock rows for all 12 vehicles.
INSERT INTO booking_db.vehicle_booking_lock (vehicle_id, lock_version) VALUES
    (1, 0), (2, 0), (3, 0), (4, 0), (5, 0), (6, 0),
    (7, 0), (8, 0), (9, 0), (10, 0), (11, 0), (12, 0);

-- ----------------------------------------------------------------------------
-- 4. DRIVERS (8 drivers, unique emails & unique fake license numbers)
-- ----------------------------------------------------------------------------
INSERT INTO driver_db.driver (id, name, email, license_number, specialization) VALUES
    (1, 'Rajesh Chouhan', 'rajesh.chouhan@example.com', 'MP-09-2021-000101', 'Highway'),
    (2, 'Mahesh Tiwari',  'mahesh.tiwari@example.com',  'MP-09-2020-000204', 'EV'),
    (3, 'Suresh Yadav',   'suresh.yadav@example.com',   'MP-04-2019-000317', 'City & Airport'),
    (4, 'Deepak Malviya', 'deepak.malviya@example.com', 'MP-13-2022-000428', 'Hill Station'),
    (5, 'Amit Saxena',    'amit.saxena@example.com',    'MH-12-2018-000539', 'Luxury'),
    (6, 'Sunil Pawar',    'sunil.pawar@example.com',    'GJ-01-2021-000642', 'Outstation'),
    (7, 'Vikas Rathore',  'vikas.rathore@example.com',  'RJ-14-2020-000755', 'Corporate'),
    (8, 'Prakash Sen',    'prakash.sen@example.com',    'MP-09-2023-000866', 'Family Tours');

-- ----------------------------------------------------------------------------
-- 5. TRIPS (15 trips using valid vehicles & drivers, Indian routes)
--    Covers every vehicle 1..12 so feedback always matches trip.vehicleid.
-- ----------------------------------------------------------------------------
INSERT INTO trip_db.trip (id, title, route_details, vehicleid, driverid, duedate) VALUES
    (1,  'Bhopal Business Express',  'Indore to Bhopal (NH-46)',          1,  1, DATE_SUB(CURDATE(), INTERVAL 43 DAY)),
    (2,  'Mahakaleshwar Darshan',    'Indore to Ujjain',                  2,  3, DATE_SUB(CURDATE(), INTERVAL 38 DAY)),
    (3,  'Maheshwar Heritage Run',   'Indore to Maheshwar',               3,  8, DATE_SUB(CURDATE(), INTERVAL 34 DAY)),
    (4,  'Omkareshwar Pilgrimage',   'Indore to Omkareshwar',             4,  4, DATE_SUB(CURDATE(), INTERVAL 30 DAY)),
    (5,  'Eco Airport Shuttle',      'Indore City to Devi Ahilya Airport',5,  2, DATE_SUB(CURDATE(), INTERVAL 26 DAY)),
    (6,  'Mandu Fort Day Trip',      'Indore to Mandu',                   6,  1, DATE_SUB(CURDATE(), INTERVAL 22 DAY)),
    (7,  'VIP Corporate Transfer',   'Indore to Bhopal VIP Road',         7,  5, DATE_SUB(CURDATE(), INTERVAL 19 DAY)),
    (8,  'Family Temple Tour',       'Ujjain to Omkareshwar via Indore',  8,  8, DATE_SUB(CURDATE(), INTERVAL 16 DAY)),
    (9,  'Pachmarhi Hill Retreat',   'Bhopal to Pachmarhi',               9,  4, DATE_SUB(CURDATE(), INTERVAL 14 DAY)),
    (10, 'Dewas Tech Corridor',      'Indore to Dewas',                   10, 2, DATE_SUB(CURDATE(), INTERVAL 12 DAY)),
    (11, 'Executive Highway Drive',  'Indore to Ahmedabad',               11, 5, DATE_SUB(CURDATE(), INTERVAL 10 DAY)),
    (12, 'Weekend City Hop',         'Indore to Pithampur & Mhow',        12, 3, DATE_SUB(CURDATE(), INTERVAL 8 DAY)),
    (13, 'Sanchi Stupa Excursion',   'Bhopal to Sanchi',                  1,  7, DATE_SUB(CURDATE(), INTERVAL 5 DAY)),
    (14, 'Mumbai Expressway Run',    'Pune to Mumbai',                    6,  6, DATE_ADD(CURDATE(), INTERVAL 3 DAY)),
    (15, 'Royal Mewar Circuit',      'Jaipur to Udaipur',                 4,  7, DATE_ADD(CURDATE(), INTERVAL 9 DAY));

-- ----------------------------------------------------------------------------
-- 6. BOOKINGS (25 bookings: 15 completed, 3 ongoing, 4 upcoming, 3 cancelled)
--    - status: BOOKED or CANCELLED only
--    - end_date = start_date + duration_days - 1
--    - total_amount = vehicle.daily_fee * duration_days
--    - No overlapping BOOKED dates for the same vehicle
--    - Main demo customer (id=2, customer1@example.com): bookings 1, 2, 13
--      (completed), 16 (ongoing), 19 (upcoming/PENDING), 23 (cancelled/REFUNDED)
-- ----------------------------------------------------------------------------
INSERT INTO booking_db.booking
    (id, booking_date, customerid, vehicleid, start_date, end_date, duration_days, status, total_amount, currency)
VALUES
    -- 15 Completed BOOKED bookings (end_date < CURDATE())
    (1,  DATE_SUB(CURDATE(), INTERVAL 48 DAY), 2,  1,  DATE_SUB(CURDATE(), INTERVAL 45 DAY), DATE_SUB(CURDATE(), INTERVAL 43 DAY), 3, 'BOOKED',    5400.00,  'INR'),
    (2,  DATE_SUB(CURDATE(), INTERVAL 40 DAY), 2,  3,  DATE_SUB(CURDATE(), INTERVAL 36 DAY), DATE_SUB(CURDATE(), INTERVAL 34 DAY), 3, 'BOOKED',    9600.00,  'INR'),
    (3,  DATE_SUB(CURDATE(), INTERVAL 44 DAY), 3,  2,  DATE_SUB(CURDATE(), INTERVAL 40 DAY), DATE_SUB(CURDATE(), INTERVAL 38 DAY), 3, 'BOOKED',    4200.00,  'INR'),
    (4,  DATE_SUB(CURDATE(), INTERVAL 35 DAY), 4,  4,  DATE_SUB(CURDATE(), INTERVAL 32 DAY), DATE_SUB(CURDATE(), INTERVAL 30 DAY), 3, 'BOOKED',    10800.00, 'INR'),
    (5,  DATE_SUB(CURDATE(), INTERVAL 30 DAY), 5,  5,  DATE_SUB(CURDATE(), INTERVAL 28 DAY), DATE_SUB(CURDATE(), INTERVAL 26 DAY), 3, 'BOOKED',    7800.00,  'INR'),
    (6,  DATE_SUB(CURDATE(), INTERVAL 27 DAY), 6,  6,  DATE_SUB(CURDATE(), INTERVAL 24 DAY), DATE_SUB(CURDATE(), INTERVAL 22 DAY), 3, 'BOOKED',    6600.00,  'INR'),
    (7,  DATE_SUB(CURDATE(), INTERVAL 25 DAY), 7,  7,  DATE_SUB(CURDATE(), INTERVAL 20 DAY), DATE_SUB(CURDATE(), INTERVAL 19 DAY), 2, 'BOOKED',    13000.00, 'INR'),
    (8,  DATE_SUB(CURDATE(), INTERVAL 21 DAY), 8,  8,  DATE_SUB(CURDATE(), INTERVAL 18 DAY), DATE_SUB(CURDATE(), INTERVAL 16 DAY), 3, 'BOOKED',    7200.00,  'INR'),
    (9,  DATE_SUB(CURDATE(), INTERVAL 20 DAY), 9,  9,  DATE_SUB(CURDATE(), INTERVAL 16 DAY), DATE_SUB(CURDATE(), INTERVAL 14 DAY), 3, 'BOOKED',    8400.00,  'INR'),
    (10, DATE_SUB(CURDATE(), INTERVAL 17 DAY), 10, 10, DATE_SUB(CURDATE(), INTERVAL 14 DAY), DATE_SUB(CURDATE(), INTERVAL 12 DAY), 3, 'BOOKED',    4800.00,  'INR'),
    (11, DATE_SUB(CURDATE(), INTERVAL 15 DAY), 11, 11, DATE_SUB(CURDATE(), INTERVAL 11 DAY), DATE_SUB(CURDATE(), INTERVAL 10 DAY), 2, 'BOOKED',    14400.00, 'INR'),
    (12, DATE_SUB(CURDATE(), INTERVAL 13 DAY), 3,  12, DATE_SUB(CURDATE(), INTERVAL 10 DAY), DATE_SUB(CURDATE(), INTERVAL 8 DAY),  3, 'BOOKED',    4500.00,  'INR'),
    (13, DATE_SUB(CURDATE(), INTERVAL 10 DAY), 2,  1,  DATE_SUB(CURDATE(), INTERVAL 7 DAY),  DATE_SUB(CURDATE(), INTERVAL 5 DAY),  3, 'BOOKED',    5400.00,  'INR'),
    (14, DATE_SUB(CURDATE(), INTERVAL 14 DAY), 4,  5,  DATE_SUB(CURDATE(), INTERVAL 12 DAY), DATE_SUB(CURDATE(), INTERVAL 11 DAY), 2, 'BOOKED',    5200.00,  'INR'),
    (15, DATE_SUB(CURDATE(), INTERVAL 9 DAY),  5,  9,  DATE_SUB(CURDATE(), INTERVAL 6 DAY),  DATE_SUB(CURDATE(), INTERVAL 5 DAY),  2, 'BOOKED',    5600.00,  'INR'),
    -- 3 Ongoing BOOKED bookings (start_date <= CURDATE() <= end_date)
    (16, DATE_SUB(CURDATE(), INTERVAL 3 DAY),  2,  6,  DATE_SUB(CURDATE(), INTERVAL 1 DAY),  DATE_ADD(CURDATE(), INTERVAL 2 DAY),  4, 'BOOKED',    8800.00,  'INR'),
    (17, DATE_SUB(CURDATE(), INTERVAL 5 DAY),  6,  3,  DATE_SUB(CURDATE(), INTERVAL 2 DAY),  DATE_ADD(CURDATE(), INTERVAL 2 DAY),  5, 'BOOKED',    16000.00, 'INR'),
    (18, DATE_SUB(CURDATE(), INTERVAL 2 DAY),  7,  12, CURDATE(),                            DATE_ADD(CURDATE(), INTERVAL 2 DAY),  3, 'BOOKED',    4500.00,  'INR'),
    -- 4 Upcoming BOOKED bookings (start_date > CURDATE())
    (19, CURDATE(),                            2,  4,  DATE_ADD(CURDATE(), INTERVAL 4 DAY),  DATE_ADD(CURDATE(), INTERVAL 6 DAY),  3, 'BOOKED',    10800.00, 'INR'),
    (20, DATE_SUB(CURDATE(), INTERVAL 1 DAY),  8,  2,  DATE_ADD(CURDATE(), INTERVAL 5 DAY),  DATE_ADD(CURDATE(), INTERVAL 8 DAY),  4, 'BOOKED',    5600.00,  'INR'),
    (21, CURDATE(),                            9,  10, DATE_ADD(CURDATE(), INTERVAL 8 DAY),  DATE_ADD(CURDATE(), INTERVAL 9 DAY),  2, 'BOOKED',    3200.00,  'INR'),
    (22, CURDATE(),                            10, 8,  DATE_ADD(CURDATE(), INTERVAL 10 DAY), DATE_ADD(CURDATE(), INTERVAL 12 DAY), 3, 'BOOKED',    7200.00,  'INR'),
    -- 3 CANCELLED bookings
    (23, DATE_SUB(CURDATE(), INTERVAL 31 DAY), 2,  7,  DATE_SUB(CURDATE(), INTERVAL 28 DAY), DATE_SUB(CURDATE(), INTERVAL 27 DAY), 2, 'CANCELLED', 13000.00, 'INR'),
    (24, DATE_SUB(CURDATE(), INTERVAL 2 DAY),  11, 11, DATE_ADD(CURDATE(), INTERVAL 6 DAY),  DATE_ADD(CURDATE(), INTERVAL 7 DAY),  2, 'CANCELLED', 14400.00, 'INR'),
    (25, DATE_SUB(CURDATE(), INTERVAL 1 DAY),  3,  9,  DATE_ADD(CURDATE(), INTERVAL 3 DAY),  DATE_ADD(CURDATE(), INTERVAL 4 DAY),  2, 'CANCELLED', 5600.00,  'INR');

-- ----------------------------------------------------------------------------
-- 7. PAYMENTS (25 matching payments: 18 PAID, 4 PENDING, 2 REFUNDED, 1 CANCELLED)
--    All Razorpay IDs start with "demo_".
-- ----------------------------------------------------------------------------
INSERT INTO payment_db.payment
    (id, bookingid, customerid, amount, currency, payment_date, status, razorpay_order_id, razorpay_payment_id, razorpay_refund_id, razorpay_signature, refund_status)
VALUES
    -- 15 PAID payments matching completed bookings 1..15
    (1,  1,  2,  5400.00,  'INR', DATE_SUB(CURDATE(), INTERVAL 48 DAY), 'PAID',      'demo_order_001', 'demo_pay_001', NULL,             NULL, NULL),
    (2,  2,  2,  9600.00,  'INR', DATE_SUB(CURDATE(), INTERVAL 40 DAY), 'PAID',      'demo_order_002', 'demo_pay_002', NULL,             NULL, NULL),
    (3,  3,  3,  4200.00,  'INR', DATE_SUB(CURDATE(), INTERVAL 44 DAY), 'PAID',      'demo_order_003', 'demo_pay_003', NULL,             NULL, NULL),
    (4,  4,  4,  10800.00, 'INR', DATE_SUB(CURDATE(), INTERVAL 35 DAY), 'PAID',      'demo_order_004', 'demo_pay_004', NULL,             NULL, NULL),
    (5,  5,  5,  7800.00,  'INR', DATE_SUB(CURDATE(), INTERVAL 30 DAY), 'PAID',      'demo_order_005', 'demo_pay_005', NULL,             NULL, NULL),
    (6,  6,  6,  6600.00,  'INR', DATE_SUB(CURDATE(), INTERVAL 27 DAY), 'PAID',      'demo_order_006', 'demo_pay_006', NULL,             NULL, NULL),
    (7,  7,  7,  13000.00, 'INR', DATE_SUB(CURDATE(), INTERVAL 25 DAY), 'PAID',      'demo_order_007', 'demo_pay_007', NULL,             NULL, NULL),
    (8,  8,  8,  7200.00,  'INR', DATE_SUB(CURDATE(), INTERVAL 21 DAY), 'PAID',      'demo_order_008', 'demo_pay_008', NULL,             NULL, NULL),
    (9,  9,  9,  8400.00,  'INR', DATE_SUB(CURDATE(), INTERVAL 20 DAY), 'PAID',      'demo_order_009', 'demo_pay_009', NULL,             NULL, NULL),
    (10, 10, 10, 4800.00,  'INR', DATE_SUB(CURDATE(), INTERVAL 17 DAY), 'PAID',      'demo_order_010', 'demo_pay_010', NULL,             NULL, NULL),
    (11, 11, 11, 14400.00, 'INR', DATE_SUB(CURDATE(), INTERVAL 15 DAY), 'PAID',      'demo_order_011', 'demo_pay_011', NULL,             NULL, NULL),
    (12, 12, 3,  4500.00,  'INR', DATE_SUB(CURDATE(), INTERVAL 13 DAY), 'PAID',      'demo_order_012', 'demo_pay_012', NULL,             NULL, NULL),
    (13, 13, 2,  5400.00,  'INR', DATE_SUB(CURDATE(), INTERVAL 10 DAY), 'PAID',      'demo_order_013', 'demo_pay_013', NULL,             NULL, NULL),
    (14, 14, 4,  5200.00,  'INR', DATE_SUB(CURDATE(), INTERVAL 14 DAY), 'PAID',      'demo_order_014', 'demo_pay_014', NULL,             NULL, NULL),
    (15, 15, 5,  5600.00,  'INR', DATE_SUB(CURDATE(), INTERVAL 9 DAY),  'PAID',      'demo_order_015', 'demo_pay_015', NULL,             NULL, NULL),
    -- Ongoing bookings 16..18 (2 PAID, 1 PENDING)
    (16, 16, 2,  8800.00,  'INR', DATE_SUB(CURDATE(), INTERVAL 3 DAY),  'PAID',      'demo_order_016', 'demo_pay_016', NULL,             NULL, NULL),
    (17, 17, 6,  16000.00, 'INR', DATE_SUB(CURDATE(), INTERVAL 5 DAY),  'PAID',      'demo_order_017', 'demo_pay_017', NULL,             NULL, NULL),
    (18, 18, 7,  4500.00,  'INR', DATE_SUB(CURDATE(), INTERVAL 2 DAY),  'PENDING',   NULL,             NULL,           NULL,             NULL, NULL),
    -- Upcoming bookings 19..22 (1 PAID, 3 PENDING; #19 is customer1's PENDING payment)
    (19, 19, 2,  10800.00, 'INR', CURDATE(),                            'PENDING',   NULL,             NULL,           NULL,             NULL, NULL),
    (20, 20, 8,  5600.00,  'INR', DATE_SUB(CURDATE(), INTERVAL 1 DAY),  'PAID',      'demo_order_020', 'demo_pay_020', NULL,             NULL, NULL),
    (21, 21, 9,  3200.00,  'INR', CURDATE(),                            'PENDING',   NULL,             NULL,           NULL,             NULL, NULL),
    (22, 22, 10, 7200.00,  'INR', CURDATE(),                            'PENDING',   NULL,             NULL,           NULL,             NULL, NULL),
    -- Cancelled bookings 23..25 (2 REFUNDED, 1 CANCELLED; #23 is customer1's refund)
    (23, 23, 2,  13000.00, 'INR', DATE_SUB(CURDATE(), INTERVAL 29 DAY), 'REFUNDED',  'demo_order_023', 'demo_pay_023', 'demo_rfnd_023',  NULL, 'processed'),
    (24, 24, 11, 14400.00, 'INR', DATE_SUB(CURDATE(), INTERVAL 1 DAY),  'REFUNDED',  'demo_order_024', 'demo_pay_024', 'demo_rfnd_024',  NULL, 'processed'),
    (25, 25, 3,  5600.00,  'INR', DATE_SUB(CURDATE(), INTERVAL 1 DAY),  'CANCELLED', NULL,             NULL,           NULL,             NULL, NULL);

-- ----------------------------------------------------------------------------
-- 8. FEEDBACK (15 entries, 1-to-1 with completed non-cancelled bookings 1..15)
--    Each links to the exact booking.customerid and a trip with the same vehicleid.
--    Ratings: 1..5 (mostly 4-5 with a few 2-3). Comments <= 255 chars.
-- ----------------------------------------------------------------------------
INSERT INTO feedback_db.feedback
    (id, bookingid, customerid, tripid, ratingscore, comments, feedbackdate)
VALUES
    (1,  1,  2,  1,  5, 'Spotless Dzire and smooth ride from Indore to Bhopal. Punctual pickup and polite driver.',                 DATE_SUB(CURDATE(), INTERVAL 42 DAY)),
    (2,  2,  2,  3,  4, 'Comfortable Innova Crysta for our family trip to Maheshwar. Good mileage and clean interiors.',            DATE_SUB(CURDATE(), INTERVAL 33 DAY)),
    (3,  3,  3,  2,  5, 'Early morning Ujjain darshan trip went seamlessly. Very courteous driver and well-kept i20.',              DATE_SUB(CURDATE(), INTERVAL 37 DAY)),
    (4,  4,  4,  4,  4, 'XUV700 handled the Omkareshwar ghats effortlessly. Slight pickup delay but great ride overall.',           DATE_SUB(CURDATE(), INTERVAL 29 DAY)),
    (5,  5,  5,  5,  5, 'Loved the quiet Nexon EV for airport runs. Charging was already at 95% on handover.',                      DATE_SUB(CURDATE(), INTERVAL 25 DAY)),
    (6,  6,  6,  6,  4, 'Honda City was super smooth on the Mandu highway. Booking and payment flow worked nicely.',                DATE_SUB(CURDATE(), INTERVAL 21 DAY)),
    (7,  7,  7,  7,  5, 'Executive E-Class experience for client pickup in Bhopal. Impeccable cleanliness and driving.',            DATE_SUB(CURDATE(), INTERVAL 18 DAY)),
    (8,  8,  8,  8,  3, 'Ertiga was spacious for seven passengers, though AC took a while to cool in afternoon traffic.',           DATE_SUB(CURDATE(), INTERVAL 15 DAY)),
    (9,  9,  9,  9,  4, 'Creta felt confident on the Pachmarhi hill climb. Would definitely book FleetFlow again.',                 DATE_SUB(CURDATE(), INTERVAL 13 DAY)),
    (10, 10, 10, 10, 5, 'Great value Tiago EV for daily Indore to Dewas commute. Smooth pickup and zero hidden charges.',           DATE_SUB(CURDATE(), INTERVAL 11 DAY)),
    (11, 11, 11, 11, 5, 'BMW 5 Series was in showroom condition for the Ahmedabad highway drive. Top-notch service.',               DATE_SUB(CURDATE(), INTERVAL 9 DAY)),
    (12, 12, 3,  12, 2, 'Baleno drove fine, but handover took 25 minutes longer than expected due to paperwork.',                   DATE_SUB(CURDATE(), INTERVAL 7 DAY)),
    (13, 13, 2,  13, 4, 'Second booking with the Dzire for Sanchi excursion. Reliable as expected and fair INR pricing.',           DATE_SUB(CURDATE(), INTERVAL 4 DAY)),
    (14, 14, 4,  5,  3, 'Good EV drive overall, but would appreciate a list of fast-charging stops along the route.',               DATE_SUB(CURDATE(), INTERVAL 10 DAY)),
    (15, 15, 5,  9,  5, 'Fantastic weekend ride in the Creta. Transparent billing and quick email confirmation.',                   DATE_SUB(CURDATE(), INTERVAL 4 DAY));

-- ----------------------------------------------------------------------------
-- 9. POST-SEED INTEGRITY VERIFICATION (all checks must return 0 anomalies)
-- ----------------------------------------------------------------------------
SELECT 'CHECK_BROKEN_BOOKING_CUSTOMER' AS check_name, COUNT(*) AS issues
FROM booking_db.booking b
LEFT JOIN customer_db.customer c ON c.id = b.customerid
WHERE c.id IS NULL
UNION ALL
SELECT 'CHECK_BROKEN_BOOKING_VEHICLE', COUNT(*)
FROM booking_db.booking b
LEFT JOIN vehicle_db.vehicle v ON v.id = b.vehicleid
WHERE v.id IS NULL
UNION ALL
SELECT 'CHECK_WRONG_BOOKING_AMOUNT_OR_DATE', COUNT(*)
FROM booking_db.booking b
JOIN vehicle_db.vehicle v ON v.id = b.vehicleid
WHERE b.total_amount <> ROUND(v.daily_fee * b.duration_days, 2)
   OR b.end_date <> DATE_ADD(b.start_date, INTERVAL (b.duration_days - 1) DAY)
   OR b.currency <> 'INR'
   OR b.status NOT IN ('BOOKED', 'CANCELLED')
UNION ALL
SELECT 'CHECK_OVERLAPPING_BOOKED_DATES', COUNT(*)
FROM booking_db.booking a
JOIN booking_db.booking b
  ON a.vehicleid = b.vehicleid
 AND a.id < b.id
 AND a.status = 'BOOKED'
 AND b.status = 'BOOKED'
 AND a.start_date <= b.end_date
 AND b.start_date <= a.end_date
UNION ALL
SELECT 'CHECK_BROKEN_OR_MISMATCHED_PAYMENT', COUNT(*)
FROM payment_db.payment p
LEFT JOIN booking_db.booking b ON b.id = p.bookingid
LEFT JOIN customer_db.customer c ON c.id = p.customerid
WHERE b.id IS NULL
   OR c.id IS NULL
   OR p.customerid <> b.customerid
   OR p.amount <> b.total_amount
   OR p.currency <> 'INR'
UNION ALL
SELECT 'CHECK_NON_DEMO_RAZORPAY_IDS', COUNT(*)
FROM payment_db.payment
WHERE (razorpay_order_id IS NOT NULL AND razorpay_order_id NOT LIKE 'demo_%')
   OR (razorpay_payment_id IS NOT NULL AND razorpay_payment_id NOT LIKE 'demo_%')
   OR (razorpay_refund_id IS NOT NULL AND razorpay_refund_id NOT LIKE 'demo_%')
UNION ALL
SELECT 'CHECK_BROKEN_TRIP_REFS', COUNT(*)
FROM trip_db.trip t
LEFT JOIN vehicle_db.vehicle v ON v.id = t.vehicleid
LEFT JOIN driver_db.driver d ON d.id = t.driverid
WHERE v.id IS NULL OR d.id IS NULL
UNION ALL
SELECT 'CHECK_INVALID_FEEDBACK', COUNT(*)
FROM feedback_db.feedback f
LEFT JOIN booking_db.booking b ON b.id = f.bookingid
LEFT JOIN customer_db.customer c ON c.id = f.customerid
LEFT JOIN trip_db.trip t ON t.id = f.tripid
WHERE b.id IS NULL
   OR c.id IS NULL
   OR t.id IS NULL
   OR f.customerid <> b.customerid
   OR b.status <> 'BOOKED'
   OR b.end_date >= CURDATE()
   OR t.vehicleid <> b.vehicleid
   OR f.ratingscore < 1
   OR f.ratingscore > 5
UNION ALL
SELECT 'CHECK_MISSING_VEHICLE_LOCKS', COUNT(*)
FROM vehicle_db.vehicle v
LEFT JOIN booking_db.vehicle_booking_lock l ON l.vehicle_id = v.id
WHERE l.vehicle_id IS NULL
UNION ALL
SELECT 'CHECK_DUPLICATE_DRIVER_LICENSE', COUNT(*)
FROM (
    SELECT license_number FROM driver_db.driver GROUP BY license_number HAVING COUNT(*) > 1
) dup;

SELECT 'customer_db.customer' AS table_name, COUNT(*) AS row_count FROM customer_db.customer
UNION ALL SELECT 'vehicle_db.vehicle', COUNT(*) FROM vehicle_db.vehicle
UNION ALL SELECT 'driver_db.driver', COUNT(*) FROM driver_db.driver
UNION ALL SELECT 'booking_db.booking', COUNT(*) FROM booking_db.booking
UNION ALL SELECT 'booking_db.vehicle_booking_lock', COUNT(*) FROM booking_db.vehicle_booking_lock
UNION ALL SELECT 'booking_db.outbox_event', COUNT(*) FROM booking_db.outbox_event
UNION ALL SELECT 'payment_db.payment', COUNT(*) FROM payment_db.payment
UNION ALL SELECT 'payment_db.processed_event', COUNT(*) FROM payment_db.processed_event
UNION ALL SELECT 'trip_db.trip', COUNT(*) FROM trip_db.trip
UNION ALL SELECT 'feedback_db.feedback', COUNT(*) FROM feedback_db.feedback;
