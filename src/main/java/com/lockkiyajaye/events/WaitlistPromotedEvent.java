package com.lockkiyajaye.events;

import java.time.Instant;

/**
 * Event published when a user is successfully promoted from the waitlist to a confirmed booking.
 */
public record WaitlistPromotedEvent(
    String eventId,
    Long seatId,
    Long userId,
    Instant occurredAt
) implements DomainEvent {}
