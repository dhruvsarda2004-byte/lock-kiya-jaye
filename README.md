# Lock Kiya Jaye - High-Concurrency Seat Booking System
A distributed, event-driven seat booking platform built for scale and real-time responsiveness.

## The Problem It Solves
When thousands of users attempt to book the last available seat simultaneously, many systems fail due to database locking contention, double-booking, or high-latency responses. Lock Kiya Jaye solves this using distributed concurrency controls, an asynchronous waitlist for fairness, and a decoupled CQRS architecture to ensure the booking flow remains fast and consistent even under extreme load.

## Architecture Overview
```text
Client (Web/k6) → REST API → [BookingService] → PostgreSQL (Write Model)
                                     ↓
                      [Redis] (Waitlist ZSet + Idempotency)
                                     ↓
[CancellationService] → Kafka (seat-released) → [WaitlistConsumer] → [BookingService]
                                     ↓
[BookingService] → STOMP WebSocket → Browser (Real-time Grid Pulse)
                                     ↓
[DomainEventPublisher] → Kafka (domain-events) → [DomainEventConsumer] → Read Model (PostgreSQL)
```

## Key Engineering Decisions
- **Optimistic Locking**: Uses JPA `@Version` to handle high-concurrency seat updates without long-held database row locks.
- **Redis Sorted Set Priority Queue**: Manages the waitlist with O(log N) insertion/removal, prioritized by membership tier for business-aware fairness.
- **Kafka-Driven Async Promotion**: When a seat is cancelled, a `seat-released` event triggers an asynchronous background promotion of the top waitlisted user, decoupling the cancellation speed from the promotion logic.
- **WebSocket Real-time Broadcast**: Integrated via `TransactionSynchronizationManager` to ensure seat status updates are only broadcast to clients *after* the database transaction successfully commits.
- **CQRS + Event Sourcing**: Implements a clean separation between the command (booking) and query (audit) sides using Kafka as an immutable audit log and specialized read-side projections for high-speed analysis.

## How to Run
```bash
git clone <repo-url>
cd lock-kiya-jaye
docker compose up --build
```
After the containers are ready, open `http://localhost:8080/seat-map.html?eventId=1` to view the live booking dashboard.

## API Endpoints
| Method | Endpoint | Description |
| :--- | :--- | :--- |
| `POST` | `/api/bookings` | Attempt to book a seat (Confirmed or Waitlisted). |
| `DELETE` | `/api/bookings/{id}` | Cancel an existing booking and release the seat. |
| `GET` | `/api/events/{eventId}/seats` | Fetch current snapshot of all seats for an event. |
| `GET` | `/api/audit/seats/{seatId}/history` | Retrieve full chronological audit trail for a seat. |
| `GET` | `/api/audit/users/{userId}/bookings` | List all booking summaries for a specific user. |
| `GET` | `/api/audit/events` | Query the global domain event log with optional type filtering. |

## Tech Stack
| Technology | Purpose |
| :--- | :--- |
| Java 21 | Modern LTS platform with Record support for Domain Events. |
| Spring Boot 3.3.4 | Core framework for Dependency Injection and Web endpoints. |
| PostgreSQL | Durable write-model for transactional consistency and CQRS read-model. |
| Redis | High-speed waitlist management and idempotency de-duplication. |
| Apache Kafka | Backbone for asynchronous state changes and event sourcing audit log. |
| STOMP-over-WS | Real-time seat status broadcasting to frontend clients. |

## Running Tests
Run the entire test suite using Maven:
```bash
./mvnw test
```
**Note**: The project uses **Testcontainers** to spin up real, ephemeral instances of PostgreSQL, Redis, and Kafka during the test phase. No mocks are used for the infrastructure, ensuring high-fidelity integration testing.

## 🚀 Performance Benchmarking

### Flash Sale Load Test (k6)
The system is designed to handle high-concurrency "Flash Sale" scenarios where thousands of users attempt to book a limited set of seats simultaneously.

#### Run Locally
1. Ensure the application is running at `http://localhost:8080`.
2. Prepare the test data (seeds 100 available seats for event 1):
   ```bash
   # Using docker exec if postgres is in docker
   cat load-tests/setup.sql | docker exec -i $(docker ps -qf "name=postgres") psql -U postgres -d lockkiyajaye
   ```
3. Run the k6 script (requires [k6](https://k6.io/docs/getting-started/installation/)):
   ```bash
   k6 run load-tests/flash-sale.js
   ```

### Latest Results
| Metric | Result | Target |
|--------|--------|--------|
| Virtual Users (VUs) | 5,000 | - |
| Total Requests | ~6,000 | - |
| Successful Bookings | 100 | Exactly 100 |
| Duplicate Bookings | 0 | Exactly 0 |
| P99 Response Time | {{P99_MS}}ms | < 500ms |
| Throughput (RPS) | {{RPS}} | > 200 req/s |

### CI/CD Integration
Performance is automatically validated on every PR via GitHub Actions. The build will **fail** if:
- Any duplicate bookings for the same `requestId` are detected.
- Total successful bookings do not equal the available capacity.
- P99 latency exceeds 800ms.

