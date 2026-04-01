package com.lockkiyajaye.controller;

import com.lockkiyajaye.dto.CreateEventRequest;
import com.lockkiyajaye.dto.CreateSeatsRequest;
import com.lockkiyajaye.dto.BookingResponse;
import com.lockkiyajaye.entity.Event;
import com.lockkiyajaye.service.AdminService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/admin")
@RequiredArgsConstructor
public class AdminController {

    private final AdminService adminService;

    @PostMapping("/events")
    public Map<String, Long> createEvent(@Valid @RequestBody CreateEventRequest request) {
        Event event = adminService.createEvent(request);
        return Map.of("eventId", event.getId());
    }

    @PostMapping("/events/{eventId}/seats")
    public Map<String, Object> createSeats(
        @PathVariable Long eventId,
        @Valid @RequestBody CreateSeatsRequest request
    ) {
        int created = adminService.createSeats(eventId, request);
        return Map.of("eventId", eventId, "created", created);
    }

    @GetMapping("/events/{eventId}/bookings")
    public List<BookingResponse> getBookingsForEvent(@PathVariable Long eventId) {
        return adminService.getBookingsForEvent(eventId);
    }
}

