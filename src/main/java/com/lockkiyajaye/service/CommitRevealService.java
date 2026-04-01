package com.lockkiyajaye.service;

import com.lockkiyajaye.dto.RevealResult;
import com.lockkiyajaye.dto.VerificationResult;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.Timestamp;
import java.util.HexFormat;
import java.util.Map;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
public class CommitRevealService {

    private final JdbcTemplate jdbcTemplate;

    /**
     * Fetches an existing commitment for a seat.
     */
    public Map<String, Object> getCommitment(Long seatId) {
        return jdbcTemplate.query(
            "SELECT seat_id, commitment_hash, created_at FROM queue_commitments WHERE seat_id = ?",
            rs -> {
                if (rs.next()) {
                    return Map.of(
                        "seatId", rs.getLong("seat_id"),
                        "commitmentHash", rs.getString("commitment_hash"),
                        "createdAt", rs.getTimestamp("created_at").toInstant()
                    );
                }
                return null;
            },
            seatId
        );
    }

    /**
     * Generates a commitment for a seat. Idempotent.
     */
    public String generateCommitment(Long seatId) {
        // Idempotency check
        String existingHash = jdbcTemplate.query(
            "SELECT commitment_hash FROM queue_commitments WHERE seat_id = ?",
            rs -> rs.next() ? rs.getString("commitment_hash") : null,
            seatId
        );
        if (existingHash != null) {
            return existingHash;
        }

        String secret = UUID.randomUUID().toString() + UUID.randomUUID().toString();
        String commitmentHash = sha256(secret);

        jdbcTemplate.update(
            "INSERT INTO queue_commitments (seat_id, commitment_hash, server_secret, revealed) VALUES (?, ?, ?, false) ON CONFLICT (seat_id) DO NOTHING",
            seatId, commitmentHash, secret
        );

        // Fetch the winner's data (either from us or another concurrent thread)
        return jdbcTemplate.queryForObject(
            "SELECT commitment_hash FROM queue_commitments WHERE seat_id = ?",
            String.class,
            seatId
        );
    }

    /**
     * Generates a position token for a user.
     */
    public String generatePositionToken(Long userId, Long seatId, long queueScore) {
        String serverSecret = jdbcTemplate.queryForObject(
            "SELECT server_secret FROM queue_commitments WHERE seat_id = ?",
            String.class,
            seatId
        );

        String raw = userId + ":" + seatId + ":" + queueScore + ":" + serverSecret;
        String positionToken = sha256(raw);

        jdbcTemplate.update(
            "INSERT INTO waitlist_position_tokens (user_id, seat_id, position_token, queue_score, joined_at) VALUES (?, ?, ?, ?, now()) ON CONFLICT (user_id, seat_id) DO NOTHING",
            userId, seatId, positionToken, queueScore
        );

        // Fetch the winner's data (either from us or another concurrent thread)
        return jdbcTemplate.queryForObject(
            "SELECT position_token FROM waitlist_position_tokens WHERE user_id = ? AND seat_id = ?",
            String.class,
            userId, seatId
        );
    }

    /**
     * Reveals the secret for a seat.
     */
    public RevealResult revealSecret(Long seatId) {
        Timestamp now = new Timestamp(System.currentTimeMillis());
        jdbcTemplate.update(
            "UPDATE queue_commitments SET revealed = true, revealed_at = ? WHERE seat_id = ?",
            now, seatId
        );

        return jdbcTemplate.queryForObject(
            "SELECT seat_id, server_secret, commitment_hash, revealed_at FROM queue_commitments WHERE seat_id = ?",
            (rs, rowNum) -> new RevealResult(
                rs.getLong("seat_id"),
                rs.getString("server_secret"),
                rs.getString("commitment_hash"),
                rs.getTimestamp("revealed_at").toInstant()
            ),
            seatId
        );
    }

    /**
     * Verifies a provided position token.
     */
    public VerificationResult verifyPosition(Long userId, Long seatId, String tokenProvidedByUser) {
        var tokenInfo = jdbcTemplate.query(
            "SELECT position_token, queue_score FROM waitlist_position_tokens WHERE user_id = ? AND seat_id = ?",
            rs -> rs.next() ? new Object[]{rs.getString("position_token"), rs.getLong("queue_score")} : null,
            userId, seatId
        );

        if (tokenInfo == null) {
            return new VerificationResult(false, false, 0, "No position token found for this user and seat.");
        }

        String storedToken = (String) tokenInfo[0];
        long queueScore = (long) tokenInfo[1];

        var commitmentInfo = jdbcTemplate.query(
            "SELECT revealed, server_secret, commitment_hash FROM queue_commitments WHERE seat_id = ?",
            rs -> rs.next() ? new Object[]{rs.getBoolean("revealed"), rs.getString("server_secret"), rs.getString("commitment_hash")} : null,
            seatId
        );

        if (commitmentInfo == null) {
            return new VerificationResult(false, false, queueScore, "Commitment not found for seat.");
        }

        boolean revealed = (boolean) commitmentInfo[0];
        String serverSecret = (String) commitmentInfo[1];
        String commitmentHash = (String) commitmentInfo[2];

        boolean tokensMatch = storedToken.equals(tokenProvidedByUser);

        if (!revealed) {
            String message = tokensMatch 
                ? "Position verified. Secret not yet revealed — full proof available after seat is assigned."
                : "Token mismatch. Position not verified.";
            return new VerificationResult(tokensMatch, false, queueScore, message);
        } else {
            // Revealed: Perform full cryptographic verification
            String expectedToken = sha256(userId + ":" + seatId + ":" + queueScore + ":" + serverSecret);
            boolean fullProofValid = tokensMatch && expectedToken.equals(storedToken);
            
            // Also verify the server secret against the commitment hash
            boolean secretValid = sha256(serverSecret).equals(commitmentHash);

            if (fullProofValid && secretValid) {
                return new VerificationResult(true, true, queueScore, "Fully verified against revealed secret. Queue position was not tampered with.");
            } else {
                return new VerificationResult(false, true, queueScore, "Verification failed against revealed secret.");
            }
        }
    }

    private String sha256(String input) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] encodedhash = digest.digest(input.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(encodedhash);
        } catch (NoSuchAlgorithmException e) {
            throw new RuntimeException("SHA-256 algorithm not found", e);
        }
    }
}
