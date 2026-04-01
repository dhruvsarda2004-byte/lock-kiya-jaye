package com.lockkiyajaye.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.time.Instant;

/**
 * DTO for broadcasting seat status updates via WebSocket.
 */
public record SeatStatusMessage(
    @JsonProperty("seatId") Long seatId,
    @JsonProperty("eventId") Long eventId,
    @JsonProperty("status") String status,
    @JsonProperty("bookedByUserId") Long bookedByUserId,
    @JsonProperty("timestamp") Instant timestamp
) {}
