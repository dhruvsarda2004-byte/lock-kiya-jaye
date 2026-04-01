package com.lockkiyajaye.controller;

import com.lockkiyajaye.dto.RevealResult;
import com.lockkiyajaye.dto.VerificationResult;
import com.lockkiyajaye.service.CommitRevealService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/waitlist")
@RequiredArgsConstructor
public class FairQueueController {

    private final CommitRevealService commitRevealService;

    @GetMapping("/commitment/{seatId}")
    public ResponseEntity<Map<String, Object>> getCommitment(@PathVariable Long seatId) {
        Map<String, Object> commitment = commitRevealService.getCommitment(seatId);
        if (commitment == null) {
            return ResponseEntity.notFound().build();
        }
        return ResponseEntity.ok(commitment);
    }

    @GetMapping("/verify")
    public VerificationResult verifyPosition(
        @RequestParam Long userId,
        @RequestParam Long seatId,
        @RequestParam String token
    ) {
        return commitRevealService.verifyPosition(userId, seatId, token);
    }

    @GetMapping("/reveal/{seatId}")
    public Map<String, Object> revealSecret(@PathVariable Long seatId) {
        RevealResult result = commitRevealService.revealSecret(seatId);
        return Map.of(
            "seatId", result.seatId(),
            "serverSecret", result.serverSecret(),
            "commitmentHash", result.commitmentHash(),
            "revealedAt", result.revealedAt(),
            "verificationInstructions", "Verify independently: SHA256(userId:seatId:queueScore:serverSecret) should equal your positionToken"
        );
    }
}
