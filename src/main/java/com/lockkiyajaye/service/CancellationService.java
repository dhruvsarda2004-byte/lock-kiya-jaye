package com.lockkiyajaye.service;

import com.lockkiyajaye.dto.SeatReleasedEvent;
import com.lockkiyajaye.entity.Booking;
import com.lockkiyajaye.entity.Seat;
import com.lockkiyajaye.repository.BookingRepository;
import com.lockkiyajaye.repository.SeatRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.kafka.core.KafkaTemplate;
import com.lockkiyajaye.exception.BookingNotFoundException;
import com.lockkiyajaye.security.SecurityUtils;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import com.lockkiyajaye.dto.SeatStatusMessage;
import com.lockkiyajaye.events.*;
import java.util.UUID;
import java.time.Instant;

@Service
@RequiredArgsConstructor
@Slf4j
public class CancellationService {

    private final BookingRepository bookingRepository;
    private final SeatRepository seatRepository;

    @Value("${app.kafka.topic.seat-released}")
    private String seatReleasedTopic;

    private final KafkaTemplate<String, SeatReleasedEvent> seatReleasedKafkaTemplate;
    private final SeatStatusBroadcaster broadcaster;
    private final DomainEventPublisher domainEventPublisher;

    @Transactional
    public void cancelBooking(Long bookingId) {
        Booking booking = bookingRepository.findById(bookingId)
            .orElseThrow(() -> new BookingNotFoundException("Booking not found"));
        
        Long currentUserId = SecurityUtils.getCurrentUserId();
        if (!booking.getUser().getId().equals(currentUserId)) {
            throw new AccessDeniedException("You can only cancel your own bookings");
        }

        Long userId = booking.getUser().getId();

        SeatReleasedEvent event = cancelBookingInTransaction(bookingId);

        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                log.info("Publishing SeatReleasedEvent: eventId={}, seatId={}", event.getEventId(), event.getSeatId());
                seatReleasedKafkaTemplate.send(seatReleasedTopic, String.valueOf(event.getEventId()), event);
                broadcaster.broadcastSeatUpdate(new SeatStatusMessage(
                    event.getSeatId(), event.getEventId(), null, "AVAILABLE", null, null, Instant.now()
                ));
                domainEventPublisher.publish(new BookingCancelledEvent(
                    UUID.randomUUID().toString(), event.getEventId(), bookingId, event.getSeatId(), userId, Instant.now()
                ));
                domainEventPublisher.publish(new SeatStatusChangedEvent(
                    UUID.randomUUID().toString(), event.getEventId(), event.getSeatId(), "BOOKED", "AVAILABLE", Instant.now()
                ));
            }
        });
    }

    // No @Transactional here: called via self-invocation so Spring's proxy won't intercept it.
    // Runs within cancelBooking()'s transaction.
    protected SeatReleasedEvent cancelBookingInTransaction(Long bookingId) {
        Booking booking = bookingRepository.findById(bookingId)
            .orElseThrow(() -> new BookingNotFoundException("Booking not found"));

        if (booking.getStatus() == Booking.BookingStatus.CANCELLED) {
            throw new IllegalStateException("Booking already cancelled");
        }

        booking.setStatus(Booking.BookingStatus.CANCELLED);

        Seat seat = booking.getSeat();
        seat.setStatus(Seat.SeatStatus.AVAILABLE);

        bookingRepository.save(booking);
        seatRepository.save(seat);

        return new SeatReleasedEvent(
            booking.getEvent().getId(),
            seat.getId(),
            Instant.now()
        );
    }
}

