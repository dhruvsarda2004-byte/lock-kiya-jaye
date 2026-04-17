package com.lockkiyajaye.events;

import java.time.Instant;

/**
 * Event published when a user joins the waitlist for an event/seat.
 */
public record WaitlistJoinedEvent(
    String messageId,      // Unique Message UUID
    Long eventId,         // Concert/Event Entity ID
    Long seatId,
    Long userId,
    int queuePosition,
    String membershipTier,
    Instant occurredAt
) implements DomainEvent {}
