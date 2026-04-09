package com.lockkiyajaye.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class BookingResponse {
    private Long bookingId;
    private String status;
    private String message;
    private Integer waitlistPosition;
    private String positionToken;
    private String commitmentHash;
    private String idempotencyKey;
    private String razorpayOrderId;
    private Integer amountPaise;
    private String currency;
    private String razorpayKeyId;
}

