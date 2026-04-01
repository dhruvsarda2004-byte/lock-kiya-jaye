package com.lockkiyajaye.dto;

/**
 * Result of waitlist operations.
 *
 * @param positionToken The SHA-256 token used as proof of position.
 * @param commitmentHash The server's public commitment hash.
 */
public record WaitlistResponse(
    String positionToken,
    String commitmentHash
) {}
