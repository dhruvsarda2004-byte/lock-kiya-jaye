package com.lockkiyajaye.events;

import java.time.Instant;

/**
 * Event published when an existing booking is cancelled.
 */
public record BookingCancelledEvent(
    String messageId,      // Unique Message UUID
    Long eventId,         // Concert/Event Entity ID
    Long bookingId,
    Long seatId,
    Long userId,
    Instant occurredAt
) implements DomainEvent {}
