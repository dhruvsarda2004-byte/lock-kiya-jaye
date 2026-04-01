package com.lockkiyajaye.dto;

import java.time.Instant;

/**
 * Result of revealing a seat's commitment secret.
 *
 * @param seatId The ID of the seat.
 * @param serverSecret The revealed secret used to generate the commitment hash.
 * @param commitmentHash The SHA-256 hash of the secret that was previously public.
 * @param revealedAt The timestamp when the secret was revealed.
 */
public record RevealResult(
    Long seatId,
    String serverSecret,
    String commitmentHash,
    Instant revealedAt
) {}
