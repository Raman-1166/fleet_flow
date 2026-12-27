# FleetFlow — Vehicle Rental & Booking Microservices

A full-stack microservices platform for vehicle rentals, bookings, trips, driver/fleet management, customer feedback, and **Razorpay (Test Mode)** payments. Built with **Java 21**, **Spring Boot 4.1.1**, **Spring Cloud 2025.1.3**, **Apache Kafka 3.9**, **MySQL 8.0**, **Flyway**, **React 18 + Vite**, and **Docker Compose** behind a single public **Nginx** entrypoint.

---

## Features

- **JWT Authentication & Role-Based Access Control (RBAC):**
  - Stateless BCrypt-hashed authentication (`POST /api/auth/register`, `POST /api/auth/login`) and legacy account password-claim flow.
  - Enforced `CUSTOMER` and `ADMIN` roles at both the API Gateway and every downstream microservice.
  - Customers can access and manage only their own profile, bookings, payments, and feedback; management and delete operations are restricted to `ADMIN`.
- **Server-Side Pricing & Overlap Protection (`INR` / `BigDecimal`):**
  - Client-submitted amounts and statuses are ignored; booking totals are calculated server-side from vehicle `dailyFee` and `durationDays` in `INR`.
  - Pessimistic locking prevents overlapping bookings for the same vehicle under concurrent requests (`409 Conflict`).
- **Razorpay Test-Mode Payments & Webhooks:**
  - Strict **Test Mode guard** (`RAZORPAY_TEST_MODE_ONLY=true`) blocks `rzp_live_*` keys on startup/use.
  - Order creation (`POST /api/payments/orders`) returns an authoritative `order_*` and paise amount; `PAID` is recorded only after HMAC-SHA256 signature verification (`/api/payments/verify` or `payment.captured` webhook).
  - Concurrent `/verify` and `payment.captured` webhook deliveries are serialized safely via MySQL InnoDB row locks (`PESSIMISTIC_WRITE` on indexed `razorpay_order_id`) and behave idempotently.
  - If a `payment.captured` webhook arrives for an already-cancelled booking, the gateway `razorpayPaymentId` is preserved and marked `PAID` so the customer or admin can trigger a refund.
  - Refunds transition through `REFUND_PENDING` -> `REFUNDED` via `POST /api/payments/{id}/refund`, `/refund/sync`, and `refund.*` webhook events.
- **Event-Driven Reliability:**
  - Transactional Outbox (`booking_db.outbox_event`) relays `BOOKING_CREATED`, `BOOKING_UPDATED`, and `BOOKING_CANCELLED` to Kafka (`booking-events`).
  - Idempotent consumer (`payment_db.processed_event`) with exponential retry backoff and Dead-Letter Topic (`booking-events-dlt`).
  - OpenFeign connect/read timeouts, Resilience4j circuit breakers, and request correlation (`X-Request-Id`).
- **Database Isolation & Security:**
  - Separate MySQL schema per service managed with **Flyway** (`ddl-auto=validate`).
  - All secrets externalized via `.env`; only **Nginx (`:80`)** is exposed publicly on the host.

---

## Tech Stack

| Layer | Technologies |
| :--- | :--- |
| **Backend** | Java 21, Spring Boot 4.1.1, Spring Cloud 2025.1.3, Spring Security, JJWT 0.12.6, OpenFeign, Resilience4j |
| **Discovery & Gateway** | Netflix Eureka Server, Spring Cloud Gateway Server WebMVC |
| **Messaging** | Apache Kafka 3.9.0 (KRaft mode), Spring Kafka, Transactional Outbox + DLT |
| **Database & Migrations** | MySQL 8.0 (database-per-service), Spring Data JPA / Hibernate, Flyway |
| **Payments** | Razorpay REST API v1 (`https://api.razorpay.com/v1`) & Razorpay Checkout JS (**Test Mode Only**) |
| **Frontend** | React 18.3, React Router 7, Vite 6, Nginx reverse proxy |
| **Containers & CI** | Docker, Docker Compose, GitHub Actions (`.github/workflows/ci.yml`) |

---

## Architecture

```mermaid
flowchart TB
    Browser["Browser / Razorpay Webhook"] -->|"HTTP :80"| Nginx["Nginx Reverse Proxy (:80)\nSPA + /api/* proxy"]
    Nginx -->|"/api/* -> /*"| Gateway["API Gateway (:8087)\nJWT Auth + CORS + LB"]
    Gateway <-->|"Service Registry"| Eureka["Eureka Server (:8761)"]

    Gateway --> Customer["customerservice (:8080)"]
    Gateway --> Vehicle["vehicleservice (:8081)"]
    Gateway --> Driver["driverservice (:8082)"]
    Gateway --> Booking["book-service (:8083)"]
    Gateway --> Payment["paymentservice (:8084)"]
    Gateway --> Trip["tripservice (:8085)"]
    Gateway --> Feedback["feedbackservice (:8086)"]

    Booking -->|"Outbox -> booking-events"| Kafka["Apache Kafka 3.9 (:29092)"]
    Kafka -->|"Consumer + DLT"| Payment
    Booking -.->|"OpenFeign + CB"| Customer
    Booking -.->|"OpenFeign + CB"| Vehicle
    Payment -.->|"OpenFeign + CB"| Booking
    Payment -.->|"OpenFeign + CB"| Customer
    Trip -.->|"OpenFeign + CB"| Vehicle
    Trip -.->|"OpenFeign + CB"| Driver
    Feedback -.->|"OpenFeign + CB"| Booking
    Feedback -.->|"OpenFeign + CB"| Trip
    Feedback -.->|"OpenFeign + CB"| Customer

    Customer --> DB[("MySQL 8.0 (:3306)\n7 Flyway Schemas")]
    Vehicle --> DB
    Driver --> DB
    Booking --> DB
    Payment --> DB
    Trip --> DB
    Feedback --> DB

    Payment -->|"HTTPS /v1/orders, /refunds\nWebhook /api/payments/webhook"| Razorpay["Razorpay Test API\n(RAZORPAY_TEST_MODE_ONLY=true)"]
```

### Microservices & Ports

All backend, database, discovery, and Kafka ports exist **only inside the private Docker bridge network** (`rental-net`). Only Nginx port `80` is mapped to the host.

| Container / Service | Internal Port | Database Schema | Responsibility |
| :--- | :---: | :--- | :--- |
| `frontend` (`vehicle-rental-nginx`) | `80` *(public host `:80`)* | — | Serves React SPA and proxies `/api/*` to Gateway |
| `gatewayservice` | `8087` | — | JWT verification, route RBAC, CORS, load-balanced routing |
| `eurekaserver` | `8761` | — | Dynamic service registry |
| `customerservice` | `8080` | `customer_db` | Auth (`/auth/**`), admin bootstrap, customer profiles |
| `vehicleservice` | `8081` | `vehicle_db` | Fleet inventory & daily INR fee catalog |
| `driverservice` | `8082` | `driver_db` | Admin-managed driver roster & license numbers |
| `book-service` | `8083` | `booking_db` | Server-side bookings, overlap locking, transactional outbox |
| `paymentservice` | `8084` | `payment_db` | Kafka event consumer, Razorpay Test Mode orders/verify/webhooks/refunds |
| `tripservice` | `8085` | `trip_db` | Trip scheduling and assignments |
| `feedbackservice` | `8086` | `feedback_db` | Customer ratings and reviews |
| `mysql` | `3306` | All 7 schemas | MySQL 8.0 initialized via `docker/mysql/init-databases.sh` |
| `kafka` | `29092` | — | KRaft Kafka broker (`booking-events`, `booking-events-dlt`) |

---

## Setup with Docker

### Prerequisites
- Docker Desktop / Docker Engine with Docker Compose v2
- Recommended 8 GB+ host RAM (memory limits and SerialGC heap caps are pre-tuned in `docker-compose.yml` so the full 12-container stack runs comfortably within ~3 GiB container RAM)

### 1. Create `.env` from `.env.example`

```bash
cp .env.example .env
```

Edit `.env` (never commit `.env`—it is excluded by `.gitignore`) and fill in strong values:
- Database: `DB_USERNAME`, `DB_PASSWORD`, `MYSQL_ROOT_PASSWORD`
- Security: `JWT_SECRET` (minimum 32 characters)
- Initial Admin: `ADMIN_BOOTSTRAP_ENABLED=true`, `ADMIN_BOOTSTRAP_EMAIL`, `ADMIN_BOOTSTRAP_MOBILE`, `ADMIN_BOOTSTRAP_PASSWORD`
- Razorpay **Test Mode**:
  ```env
  RAZORPAY_KEY_ID=rzp_test_xxxxxxxxxxxx
  RAZORPAY_KEY_SECRET=xxxxxxxxxxxxxxxxxxxx
  RAZORPAY_WEBHOOK_SECRET=your_webhook_secret
  RAZORPAY_BASE_URL=https://api.razorpay.com/v1
  RAZORPAY_TEST_MODE_ONLY=true
  ```

### 2. Build & Start the Stack

On 8 GB hosts, build images sequentially and start core infrastructure before application services:

```bash
# Optional on 8 GB laptops: build one service at a time or run standard compose build
docker compose build

# Start database, Kafka, and Eureka first
docker compose up -d --wait mysql kafka eurekaserver

# Start domain services, API Gateway, and Nginx frontend
docker compose up -d --wait
```

Verify everything is healthy:

```bash
docker compose ps
curl http://localhost/nginx-health
curl http://localhost/api/actuator/health
```

Open the application at **http://localhost**.

---

## Razorpay Test-Mode Payment Steps

1. **Register & Log In:** Create a customer account at **http://localhost/register** (or sign in as `ADMIN` with your `.env` bootstrap credentials to add vehicles via **Vehicles -> + Add Vehicle**).
2. **Create a Booking:** Go to **Bookings**, pick a vehicle, start date, and duration in days. The backend computes the authoritative `INR` total (`dailyFee * durationDays`) and checks date overlap.
3. **Automatic Kafka Payment Record:** `book-service` writes `BOOKING_CREATED` to `booking_db.outbox_event`, relays it to Kafka `booking-events`, and `paymentservice` creates a `PENDING` payment in `payment_db`.
4. **Pay in Razorpay Test Mode:**
   - Open **Payments -> Pay with Razorpay (INR)** (calls `POST /api/payments/orders`).
   - Complete Checkout using Razorpay test credentials (e.g., Razorpay Test Card or Test UPI `success@razorpay`).
   - The frontend posts `razorpayOrderId`, `razorpayPaymentId`, and `razorpaySignature` to `POST /api/payments/verify`.
   - `paymentservice` verifies the HMAC-SHA256 signature on the server using `RAZORPAY_KEY_SECRET` and marks the payment `PAID`.
5. **Refunds:** Cancel the booking (`POST /api/books/{id}/cancel`), then click **Request Refund** (or trigger `POST /api/payments/{id}/refund`). The payment enters `REFUND_PENDING` until confirmed as `REFUNDED` via **Check Refund** (`/refund/sync`) or a `refund.processed` webhook.

---

## Razorpay Webhook Setup

`paymentservice` exposes the webhook endpoint at:

- **Direct Gateway route:** `POST /payments/webhook`
- **Public Nginx route:** `POST http://<your-host>/api/payments/webhook`

Both Nginx and Spring Security (`gatewayservice` + `paymentservice`) permit `POST /payments/webhook` **without a JWT**; authenticity is enforced via Razorpay's HMAC-SHA256 `X-Razorpay-Signature` header verified against the **raw HTTP request body** and `RAZORPAY_WEBHOOK_SECRET`.

### Supported Events & Behavior
- **`payment.captured`:**
  - Invalid/missing `X-Razorpay-Signature` -> `400 Bad Request` (no state change).
  - Valid signature with unknown `order_id`, amount mismatch, or currency mismatch -> logs warning, leaves DB unchanged, returns `200 OK` (prevents infinite gateway retries).
  - Valid signature matching a `PENDING` order -> checks `book-service`, marks `PAID`, records `razorpayPaymentId`, and matches `/verify` follow-up behavior under a MySQL InnoDB row lock (`PESSIMISTIC_WRITE`).
  - Duplicate deliveries or concurrent `/verify` + webhook calls -> safe & idempotent (`200 OK`, existing `PAID`/`REFUND_PENDING`/`REFUNDED` state preserved).
  - Captured payment for an already-`CANCELLED` booking -> logs warning, records `razorpayPaymentId`, and sets status `PAID` so it remains visible and actionable for refunds.
  - `book-service` unavailable during lookup -> returns `503 Service Unavailable` so Razorpay retries later.
- **`refund.created` / `refund.processed` / `refund.failed`:**
  - Updates `refundStatus` and moves payment state to `REFUND_PENDING`, `REFUNDED`, or back to `PAID`.

### Local Testing with Razorpay Dashboard
Because Razorpay cannot reach `http://localhost` directly from the internet, expose local port `80` with a tunnel tool (such as `ngrok http 80` or Cloudflare Tunnel) when testing live webhook deliveries:
1. Copy the HTTPS tunnel URL and configure `https://<tunnel-domain>/api/payments/webhook` in **Razorpay Dashboard -> Account & Settings -> Webhooks** (Test Mode).
2. Enable events: `payment.captured`, `refund.created`, `refund.processed`, `refund.failed`.
3. Set the matching signing secret in `.env` as `RAZORPAY_WEBHOOK_SECRET` and recreate `paymentservice` (`docker compose up -d paymentservice`).

---

## Running Tests Locally

Each service includes Spring Boot integration/security tests (requiring JDK 21 and MySQL 8 for database-backed services, plus the `.github/workflows/ci.yml` CI pipeline):

```bash
# Example: run paymentservice Razorpay & Kafka tests
mvn -f paymentservice/pom.xml test

# Frontend audit & production bundle
npm --prefix frontend audit --audit-level=moderate
npm --prefix frontend run build
```
