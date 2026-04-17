package com.lockkiyajaye.consumer;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.lockkiyajaye.events.*;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.support.Acknowledgment;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Consumer that processes domain events to maintain the CQRS read model.
 * Uses JdbcTemplate for direct, high-performance writes to specialized tables.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class DomainEventConsumer {

    private final JdbcTemplate jdbcTemplate;
    private final ObjectMapper objectMapper;

    /**
     * Main Kafka listener for the domain-events topic.
     * Implements idempotent processing by checking the domain_event_log.
     */
    @Transactional
    @KafkaListener(
        topics = "${app.events.topic:domain-events}",
        groupId = "read-model-builder",
        containerFactory = "domainEventKafkaListenerContainerFactory"
    )
    public void consume(DomainEvent event, Acknowledgment ack) {
        log.debug("Received domain event: type={}, id={}", event.getClass().getSimpleName(), event.messageId());

        try {
            // 1. Idempotency check: Ensure we haven't processed this exact event before
            if (isAlreadyProcessed(event.messageId())) {
                log.info("Duplicate event ignored: {}", event.messageId());
                ack.acknowledge();
                return;
            }

            // 2. Process the specific event type
            processEvent(event);

            // 3. Log the event raw for auditing and idempotency
            logToEventStore(event);

            // 4. Manually acknowledge successful processing
            ack.acknowledge();
            log.debug("Processed event: {}", event.messageId());

        } catch (Exception e) {
            log.error("Failed to process domain event: {}", event.messageId(), e);
            // In a production system, we might send this to a Dead Letter Topic (DLT)
            // For now, we don't acknowledge, which might lead to retries depending on Kafka config.
        }
    }

    private boolean isAlreadyProcessed(String eventId) {
        Integer count = jdbcTemplate.queryForObject(
            "SELECT count(*) FROM domain_event_log WHERE event_id = ?", 
            Integer.class, 
            eventId
        );
        return count != null && count > 0;
    }

    private void processEvent(DomainEvent event) {
        if (event instanceof BookingCreatedEvent e) {
            upsertBookingSummary(e.seatId(), e.userId(), "BOOKED", e.membershipTier(), e.occurredAt());
        } else if (event instanceof BookingCancelledEvent e) {
            updateBookingStatus(e.seatId(), e.userId(), "CANCELLED", e.occurredAt());
        } else if (event instanceof SeatStatusChangedEvent e) {
            insertSeatHistory(e.seatId(), "STATUS_CHANGE", e.fromStatus(), e.toStatus(), null, e.occurredAt());
        } else if (event instanceof WaitlistJoinedEvent e) {
            upsertBookingSummary(e.seatId(), e.userId(), "WAITLISTED", e.membershipTier(), e.occurredAt());
        } else if (event instanceof WaitlistPromotedEvent e) {
            updateBookingStatus(e.seatId(), e.userId(), "BOOKED", e.occurredAt());
        }
    }

    private void upsertBookingSummary(Long seatId, Long userId, String status, String tier, java.time.Instant occurredAt) {
        jdbcTemplate.update(
            "INSERT INTO booking_summary (seat_id, user_id, status, membership_tier, last_updated) " +
            "VALUES (?, ?, ?, ?, ?) " +
            "ON CONFLICT DO NOTHING", // In this simple log-based summary, we can also use UPDATE on conflict
            seatId, userId, status, tier, java.sql.Timestamp.from(occurredAt)
        );
        
        // If row exists, update it to keep the summary current
        jdbcTemplate.update(
            "UPDATE booking_summary SET status = ?, last_updated = ? WHERE seat_id = ? AND user_id = ?",
            status, java.sql.Timestamp.from(occurredAt), seatId, userId
        );
    }

    private void updateBookingStatus(Long seatId, Long userId, String status, java.time.Instant occurredAt) {
        jdbcTemplate.update(
            "UPDATE booking_summary SET status = ?, last_updated = ? WHERE seat_id = ? AND user_id = ?",
            status, java.sql.Timestamp.from(occurredAt), seatId, userId
        );
    }

    private void insertSeatHistory(Long seatId, String type, String from, String to, Long userId, java.time.Instant occurredAt) {
        jdbcTemplate.update(
            "INSERT INTO seat_event_history (seat_id, event_type, from_status, to_status, user_id, occurred_at) " +
            "VALUES (?, ?, ?, ?, ?, ?)",
            seatId, type, from, to, userId, java.sql.Timestamp.from(occurredAt)
        );
    }

    private void logToEventStore(DomainEvent event) throws JsonProcessingException {
        String payload = objectMapper.writeValueAsString(event);
        jdbcTemplate.update(
            "INSERT INTO domain_event_log (event_id, event_type, payload, occurred_at) VALUES (?, ?, ?::jsonb, ?)",
            event.messageId(), 
            event.getClass().getSimpleName(), 
            payload, 
            java.sql.Timestamp.from(java.time.Instant.now())
        );
    }
}
