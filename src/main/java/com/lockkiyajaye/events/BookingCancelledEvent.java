package com.lockkiyajaye.events;

import java.time.Instant;

/**
 * Event published when an existing booking is cancelled.
 */
public record BookingCancelledEvent(
    String eventId,
    Long bookingId,
    Long seatId,
    Long userId,
    Instant occurredAt
) implements DomainEvent {}
