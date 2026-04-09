package com.lockkiyajaye.controller;

import com.lockkiyajaye.dto.SeatStatusMessage;
import com.lockkiyajaye.entity.Booking;
import com.lockkiyajaye.entity.Seat;
import com.lockkiyajaye.repository.BookingRepository;
import com.lockkiyajaye.repository.SeatRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Controller to provide the initial seat map snapshot for an event.
 */
@RestController
@RequestMapping("/api/events")
@RequiredArgsConstructor
public class SeatMapController {

    private final SeatRepository seatRepository;
    private final BookingRepository bookingRepository;

    /**
     * Returns the current status of all seats for a given event.
     *
     * @param eventId the ID of the event
     * @return a list of SeatStatusMessage representing the seat map
     */
    @GetMapping("/{eventId}/seats")
    public List<SeatStatusMessage> getSeatMap(@PathVariable Long eventId) {
        List<Seat> seats = seatRepository.findByEvent_IdOrderByIdAsc(eventId);
        if (seats.isEmpty()) {
            return List.of();
        }

        Map<Long, Long> seatBookingMap = bookingRepository.findAllByEvent_Id(eventId)
                .stream()
                .filter(b -> b.getStatus() == Booking.BookingStatus.CONFIRMED || b.getStatus() == Booking.BookingStatus.PENDING_PAYMENT)
                .collect(Collectors.toMap(
                        booking -> booking.getSeat().getId(),
                        booking -> booking.getUser().getId(),
                        (existing, replacement) -> existing // Safety: should only be one confirmed booking per seat
                ));

        Instant snapshotTime = Instant.now();

        return seats.stream()
                .map(seat -> new SeatStatusMessage(
                        seat.getId(),
                        eventId,
                        seat.getSeatNumber(),
                        seat.getStatus().name(),
                        seatBookingMap.get(seat.getId()),
                        seat.getPricePaise(),
                        snapshotTime
                ))
                .toList();
    }
}
