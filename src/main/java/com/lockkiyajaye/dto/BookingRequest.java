package com.lockkiyajaye.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

public class BookingRequest {

    @NotNull
    private Long eventId;

    @NotNull
    private Long seatId;

    @NotBlank
    private String idempotencyKey;

    public BookingRequest() {
    }

    public BookingRequest(Long eventId, Long seatId, String idempotencyKey) {
        this.eventId = eventId;
        this.seatId = seatId;
        this.idempotencyKey = idempotencyKey;
    }


    public Long getEventId() {
        return eventId;
    }

    public void setEventId(Long eventId) {
        this.eventId = eventId;
    }

    public Long getSeatId() {
        return seatId;
    }

    public void setSeatId(Long seatId) {
        this.seatId = seatId;
    }

    public String getIdempotencyKey() {
        return idempotencyKey;
    }

    public void setIdempotencyKey(String idempotencyKey) {
        this.idempotencyKey = idempotencyKey;
    }
}

