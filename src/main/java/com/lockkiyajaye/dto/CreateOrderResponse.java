package com.lockkiyajaye.dto;

public record CreateOrderResponse(
    Long bookingId,
    String razorpayOrderId,
    int amountPaise,
    String currency,
    String razorpayKeyId,
    String status
) {}
