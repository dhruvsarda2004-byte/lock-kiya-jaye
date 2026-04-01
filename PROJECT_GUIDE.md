# Lock Kiya Jaye - Technical Deep Dive & Architecture

This document provides an exhaustive explanation of the **Lock Kiya Jaye** high-concurrency seat booking system. It covers the architectural design, core engineering concepts, feature set, and a guide to the most critical files in the codebase.

---

## 1. Project Overview & Problem Statement
**Lock Kiya Jaye** is designed to handle "Flash Sale" scenarios where thousands of users attempt to book a limited number of seats (e.g., concert tickets, movie premieres) at the exact same millisecond. 

Traditional systems often suffer from:
- **Deadlocks**: Multiple database transactions waiting for the same row lock.
- **Double-Booking**: Race conditions where two users are assigned the same seat.
- **Inconsistent UX**: Users not knowing if they are in a queue or if the system crashed.

This project solves these using a **Cloud-Native, Event-Driven Architecture** with distributed state management.

---

## 2. Core Architectural Concepts

### A. CQRS (Command Query Responsibility Segregation)
The system separates the **Write Model** (Booking/Cancellation) from the **Read Model** (Audit logs/Seat history). 
- **Commands**: Handled by `BookingService` and `CancellationService`, persisting to PostgreSQL.
- **Projections**: Domain events are published to Kafka, which can then be used to update separate read-optimized databases or search indexes (Event Sourcing lite).

### B. Optimistic Locking (Concurrency Control)
Instead of using heavy database row locks (`SELECT FOR UPDATE`), the project uses **JPA Optimistic Locking**.
- Every `Seat` has a `@Version` field.
- If two users try to update the same seat simultaneousy, one succeeds and the other receives an `OptimisticLockException`.
- The system catches this exception and gracefully moves the "losing" user to the **Waitlist**.

### C. Idempotency (Redis-Backed)
To prevent duplicate bookings from network retries or "double-clicks":
- Every request includes an `idempotencyKey`.
- `BookingService` checks Redis for this key before processing.
- A status of `PROCESSING` is set to handle in-flight requests, and the final response is cached for subsequent retries.

### D. Distributed Waitlist (Redis Sorted Sets)
The waitlist isn't a simple FIFO queue; it's a **Priority Queue** implemented via Redis `ZSET`.
- **Score Calculation**: `(MembershipTierPriority) + (Timestamp)`. 
- **VIP Advantage**: VIP members get a lower base score (0), putting them at the front of the line regardless of when they joined compared to regular members (base score 100,000).

### E. Event-Driven Promotion (Kafka)
When a seat is cancelled, the promotion of a waitlisted user is **Asynchronous**.
1. `CancellationService` releases the seat and publishes a `seat-released` event to Kafka.
2. `WaitlistConsumerService` listens to this event.
3. It "Pops" the top user from Redis and attempts a background booking.
4. This decouples the time-consuming promotion logic from the fast cancellation API.

---

## 3. High-Level System Flow

### Phase 1: The Booking Attempt (`POST /api/bookings`)
1. **Idempotency Guard**: Check Redis. If seen before, return cached result.
2. **Pre-Check**: Is the seat `AVAILABLE` in the DB?
3. **Optimistic Transaction**:
   - Try to set `Seat.status = BOOKED`.
   - If version conflict detected, jump to **Waitlist Phase**.
4. **Success**: 
   - Create `Booking` record.
   - Broadcast `SeatStatusMessage` via **WebSockets** (STOMP) for real-time UI updates.
   - Publish `BookingCreatedEvent` to **Kafka**.

### Phase 2: The Waitlist Phase (Fallback)
1. **Queue Insertion**: User is added to Redis ZSet with a priority score.
2. **Commit-Reveal Hash**: A cryptographic commitment is generated to allow the user to verify later that their position in the queue was handled fairly.
3. **Response**: Return `WAITLISTED` status with their current position.

### Phase 3: The Cancellation & Promotion Flow
1. **Cancellation**: Seat is marked `AVAILABLE`. `seat-released` event published.
2. **Kafka Consumer**: `WaitlistConsumerService` receives the event.
3. **Atomic Pop**: Pops the user with the lowest score (highest priority) from Redis.
4. **Promotion**: System automatically creates a booking for this user and notifies them (via WebSocket/Event).

---

## 4. Key Performance Features

| Feature | Implementation | Purpose |
| :--- | :--- | :--- |
| **Real-time Grid** | STOMP WebSockets | Instant feedback on seat availability without page refreshes. |
| **Transaction Guard** | `TransactionSynchronizationManager` | Ensures WebSocket updates are only sent *after* the DB transaction commits. |
| **Infrastructure Isolation** | Testcontainers | Full integration tests running real Postgres, Redis, and Kafka in Docker. |
| **Scalable Reads** | Kafka Domain Events | Allows horizontal scaling of the audit and reporting side of the application. |

---

## 5. Core Files to Study

If you want to understand the code, focus on these files in this specific order:

### 1. [Seat.java](file:///Users/dhruvsarda/Documents/Spring/lockkiyajaye/src/main/java/com/lockkiyajaye/entity/Seat.java)
- **Concept**: The data model for a seat.
- **Focus**: Look at `@Version`. This is the heart of the concurrency strategy.

### 2. [BookingService.java](file:///Users/dhruvsarda/Documents/Spring/lockkiyajaye/src/main/java/com/lockkiyajaye/service/BookingService.java)
- **Concept**: The main "Brain" of the booking flow.
- **Focus**: `bookSeat` method. Observe the idempotency check, the call to `tryBook`, and the fallback to `waitlistService`.

### 3. [WaitlistService.java](file:///Users/dhruvsarda/Documents/Spring/lockkiyajaye/src/main/java/com/lockkiyajaye/service/WaitlistService.java)
- **Concept**: Redis-based queue management.
- **Focus**: `addToWaitlist` and the score calculation logic using `MembershipTier`.

### 4. [WaitlistConsumerService.java](file:///Users/dhruvsarda/Documents/Spring/lockkiyajaye/src/main/java/com/lockkiyajaye/service/WaitlistConsumerService.java)
- **Concept**: The background orchestrator.
- **Focus**: `@KafkaListener` for `seat-released`. Understand how it pops a user and retries promotion.

### 5. [DomainEventPublisher.java](file:///Users/dhruvsarda/Documents/Spring/lockkiyajaye/src/main/java/com/lockkiyajaye/service/DomainEventPublisher.java)
- **Concept**: Communication backbone.
- **Focus**: How Java objects are serialized and sent to Kafka topics.

---

## 6. Technology Stack Summary
- **Backend**: Java 21, Spring Boot 3.3.4
- **Persistence**: PostgreSQL (SQL), Redis (NoSQL/Cache)
- **Messaging**: Apache Kafka (Event Bus), STOMP (WebSockets)
- **Testing**: JUnit 5, Testcontainers, Mockito
- **DevOps**: Docker, Docker Compose

---

## 7. Concept Glossary
- **Idempotency**: Ensuring an operation can be performed multiple times without changing the result beyond the initial application.
- **Optimistic Locking**: Designing a system to assume conflicts are rare, checking for them only at the point of commit.
- **Event Sourcing**: Storing every change to the system state as a sequence of immutable events.
- **Atomic Pop**: Ensuring that when multiple consumers are active, only one consumer gets a specific user from the queue.
