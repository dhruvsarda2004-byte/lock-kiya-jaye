package com.lockkiyajaye.events;

import java.time.Instant;

/**
 * Event published when a seat's availability status changes (e.g., from AVAILABLE to BOOKED).
 */
public record SeatStatusChangedEvent(
    String messageId,      // Unique Message UUID
    Long eventId,         // Concert/Event Entity ID
    Long seatId,
    String fromStatus,
    String toStatus,
    Instant occurredAt
) implements DomainEvent {}
