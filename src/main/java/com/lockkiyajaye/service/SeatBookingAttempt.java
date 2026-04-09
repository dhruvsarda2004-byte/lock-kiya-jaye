package com.lockkiyajaye.service;

import com.lockkiyajaye.entity.Booking;
import com.lockkiyajaye.entity.Seat;
import com.lockkiyajaye.entity.User;
import com.lockkiyajaye.repository.BookingRepository;
import com.lockkiyajaye.repository.EventRepository;
import com.lockkiyajaye.repository.SeatRepository;
import com.lockkiyajaye.repository.UserRepository;
import jakarta.persistence.EntityNotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.ZoneOffset;

/**
 * Isolated transactional component for seat booking attempts.
 * Runs in REQUIRES_NEW so that an OptimisticLockException only
 * rolls back THIS inner transaction, not the caller's.
 * 
 * Re-reads all entities from DB to avoid detached entity problems.
 */
@Component
@RequiredArgsConstructor
public class SeatBookingAttempt {

    private final SeatRepository seatRepository;
    private final BookingRepository bookingRepository;
    private final EventRepository eventRepository;
    private final UserRepository userRepository;

    /**
     * Attempts to book a seat in a new, independent transaction.
     * On OptimisticLockException, only this transaction rolls back.
     * 
     * @return the Booking entity if successful
     * @throws com.lockkiyajaye.exception.SeatUnavailableException if seat is not AVAILABLE
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public Booking tryBook(Long userId, Long seatId, Long eventId, String idempotencyKey) {
        // Re-read with optimistic lock in this fresh transaction
        Seat seat = seatRepository.findByIdOptimistic(seatId)
            .orElseThrow(() -> new EntityNotFoundException("Seat not found"));

        if (seat.getStatus() != Seat.SeatStatus.AVAILABLE) {
            return null; // Seat was taken between the outer check and this call
        }

        User user = userRepository.getReferenceById(userId);

        seat.setStatus(Seat.SeatStatus.LOCKED);
        seatRepository.saveAndFlush(seat);

        Booking booking = new Booking();
        booking.setUser(user);
        booking.setSeat(seat);
        booking.setEvent(eventRepository.getReferenceById(eventId));
        booking.setBookedAt(LocalDateTime.now(ZoneOffset.UTC));
        booking.setStatus(Booking.BookingStatus.PENDING_PAYMENT);
        booking.setIdempotencyKey(idempotencyKey);

        return bookingRepository.saveAndFlush(booking);
    }
}
