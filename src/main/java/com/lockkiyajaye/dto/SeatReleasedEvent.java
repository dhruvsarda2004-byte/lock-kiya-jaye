package com.lockkiyajaye.dto;

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class SeatReleasedEvent {
    private Long eventId;
    private Long seatId;
    private Instant cancelledAt;
}

