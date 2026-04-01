package com.lockkiyajaye.controller;

import com.lockkiyajaye.dto.BookingRequest;
import com.lockkiyajaye.dto.BookingResponse;
import com.lockkiyajaye.service.BookingService;
import com.lockkiyajaye.service.CancellationService;
import com.lockkiyajaye.service.WaitlistService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class BookingController {

    private final BookingService bookingService;
    private final CancellationService cancellationService;
    private final WaitlistService waitlistService;

    @PostMapping("/bookings")
    public BookingResponse bookSeat(@Valid @RequestBody BookingRequest request) {
        return bookingService.bookSeat(request, com.lockkiyajaye.security.SecurityUtils.getCurrentUserId());
    }

    @DeleteMapping("/bookings/{bookingId}")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<Void> cancelBooking(@PathVariable Long bookingId) {
        cancellationService.cancelBooking(bookingId);
        return ResponseEntity.ok().build();
    }

    @GetMapping("/bookings/{bookingId}")
    public BookingResponse getBooking(@PathVariable Long bookingId) {
        return bookingService.getBooking(bookingId);
    }

    @GetMapping("/waitlist/position")
    public Integer getWaitlistPosition(@RequestParam Long eventId) {
        Long userId = com.lockkiyajaye.security.SecurityUtils.getCurrentUserId();
        return waitlistService.getQueuePosition(userId, eventId);
    }
}

