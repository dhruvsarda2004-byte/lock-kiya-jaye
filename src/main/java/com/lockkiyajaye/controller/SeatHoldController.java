package com.lockkiyajaye.controller;

import com.lockkiyajaye.service.SeatHoldService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/holds")
@RequiredArgsConstructor
public class SeatHoldController {

    private final SeatHoldService seatHoldService;

    @PostMapping
    public ResponseEntity<Void> createHold(@RequestBody Map<String, Long> request) {
        Long userId = request.get("userId");
        Long seatId = request.get("seatId");
        
        if (userId == null || seatId == null) {
            return ResponseEntity.badRequest().build();
        }

        seatHoldService.createHold(userId, seatId);
        return ResponseEntity.ok().build();
    }

    @PostMapping("/{seatId}/confirm")
    public ResponseEntity<Void> confirmHold(@PathVariable Long seatId, @RequestBody Map<String, Object> request) {
        Long userId = Long.valueOf(request.get("userId").toString());
        Boolean paymentConfirmed = (Boolean) request.getOrDefault("paymentConfirmed", false);

        if (userId == null) {
            return ResponseEntity.badRequest().build();
        }

        if (!paymentConfirmed) {
            return ResponseEntity.badRequest().build();
        }

        seatHoldService.confirmHold(userId, seatId);
        return ResponseEntity.ok().build();
    }
}
