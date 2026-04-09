package com.lockkiyajaye.events;

import java.time.Instant;

/**
 * Event published when a payment is successfully completed via Razorpay.
 */
public record PaymentCompletedEvent(
    String eventId,
    Long bookingId,
    Long seatId,
    Long userId,
    String razorpayPaymentId,
    int amountPaise,
    Instant occurredAt
) implements DomainEvent {}
