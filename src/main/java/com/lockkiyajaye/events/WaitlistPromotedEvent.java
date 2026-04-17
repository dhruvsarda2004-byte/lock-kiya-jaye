package com.lockkiyajaye.events;

import java.time.Instant;

/**
 * Event published when a user is successfully promoted from the waitlist to a confirmed booking.
 */
public record WaitlistPromotedEvent(
    String messageId,      // Unique Message UUID
    Long eventId,         // Concert/Event Entity ID
    Long seatId,
    Long userId,
    Instant occurredAt
) implements DomainEvent {}
