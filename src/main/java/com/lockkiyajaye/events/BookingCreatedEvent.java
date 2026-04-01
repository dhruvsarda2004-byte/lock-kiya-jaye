package com.lockkiyajaye.events;

import java.time.Instant;

/**
 * Event published when a new booking is successfully created.
 */
public record BookingCreatedEvent(
    String eventId,
    Long seatId,
    Long userId,
    String membershipTier,
    String idempotencyKey,
    Instant occurredAt
) implements DomainEvent {}
