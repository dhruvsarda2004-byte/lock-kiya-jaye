package com.lockkiyajaye.dto;

public record PaymentVerificationRequest(
    String razorpayOrderId,
    String razorpayPaymentId,
    String razorpaySignature
) {}
