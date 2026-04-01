package com.lockkiyajaye.controller;

import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * REST controller for querying the CQRS read model.
 * Directly interacts with specialized read tables using JdbcTemplate for maximum query flexibility.
 */
@RestController
@RequestMapping("/api/audit")
@RequiredArgsConstructor
public class AuditQueryController {

    private final JdbcTemplate jdbcTemplate;

    /**
     * Retrieves the full event history for a specific seat.
     * Table: seat_event_history
     */
    @GetMapping("/seats/{seatId}/history")
    public List<Map<String, Object>> getSeatHistory(@PathVariable Long seatId) {
        String sql = "SELECT * FROM seat_event_history WHERE seat_id = ? ORDER BY occurred_at DESC";
        return jdbcTemplate.queryForList(sql, seatId);
    }

    /**
     * Retrieves all booking summaries for a specific user.
     * Table: booking_summary
     */
    @GetMapping("/users/{userId}/bookings")
    @PreAuthorize("#userId == authentication.principal or hasRole('ADMIN')")
    public List<Map<String, Object>> getUserBookings(@PathVariable Long userId) {
        String sql = "SELECT * FROM booking_summary WHERE user_id = ?";
        return jdbcTemplate.queryForList(sql, userId);
    }

    /**
     * Retrieves the latest 100 domain events from the global log.
     * Table: domain_event_log
     * Optional filter: eventType
     */
    @GetMapping("/events")
    public List<Map<String, Object>> getDomainEvents(
            @RequestParam(required = false) String eventType) {
        
        if (eventType != null && !eventType.isEmpty()) {
            String sql = "SELECT * FROM domain_event_log WHERE event_type = ? ORDER BY occurred_at DESC LIMIT 100";
            return jdbcTemplate.queryForList(sql, eventType);
        } else {
            String sql = "SELECT * FROM domain_event_log ORDER BY occurred_at DESC LIMIT 100";
            return jdbcTemplate.queryForList(sql);
        }
    }
}
