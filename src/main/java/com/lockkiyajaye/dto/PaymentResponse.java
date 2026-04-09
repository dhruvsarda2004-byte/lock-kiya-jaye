package com.lockkiyajaye.dto;

public record PaymentResponse(
    Long bookingId,
    String paymentStatus,
    String message
) {}
