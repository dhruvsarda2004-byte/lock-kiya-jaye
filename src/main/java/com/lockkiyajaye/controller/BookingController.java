package com.lockkiyajaye.controller;

import com.lockkiyajaye.dto.BookingRequest;
import com.lockkiyajaye.dto.BookingResponse;
import com.lockkiyajaye.service.BookingService;
import com.lockkiyajaye.service.CancellationService;
import com.lockkiyajaye.service.WaitlistService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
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
    public ResponseEntity<BookingResponse> bookSeat(@Valid @RequestBody BookingRequest request) {
        BookingResponse response = bookingService.bookSeat(request, com.lockkiyajaye.security.SecurityUtils.getCurrentUserId());
        
        if ("waitlist_unavailable".equals(response.getStatus())) {
            return ResponseEntity.status(202).body(response);
        }

        if ("WAITLISTED".equals(response.getStatus())) {
            return ResponseEntity.status(HttpStatus.CONFLICT).body(response);
        }
        
        return ResponseEntity.ok(response);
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

