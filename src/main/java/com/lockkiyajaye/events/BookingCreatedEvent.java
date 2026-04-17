package com.lockkiyajaye.events;

import java.time.Instant;

/**
 * Event published when a new booking is successfully created.
 */
public record BookingCreatedEvent(
    String messageId,      // Unique Message UUID
    Long eventId,         // Concert/Event Entity ID
    Long seatId,
    Long userId,
    String membershipTier,
    String idempotencyKey,
    Instant occurredAt
) implements DomainEvent {}
