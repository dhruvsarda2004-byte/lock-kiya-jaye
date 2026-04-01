package com.lockkiyajaye.dto;

/**
 * Result of verifying a user's position token for a seat.
 *
 * @param valid Whether the token is valid according to the current record.
 * @param revealed Whether the secret has been revealed.
 * @param queueScore The user's score in the waitlist.
 * @param message Detailed message about the verification result.
 */
public record VerificationResult(
    boolean valid,
    boolean revealed,
    long queueScore,
    String message
) {}
