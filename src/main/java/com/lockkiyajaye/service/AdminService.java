package com.lockkiyajaye.service;

import com.lockkiyajaye.dto.CreateEventRequest;
import com.lockkiyajaye.dto.CreateSeatsRequest;
import com.lockkiyajaye.dto.BookingResponse;
import com.lockkiyajaye.entity.Event;
import com.lockkiyajaye.entity.Seat;
import com.lockkiyajaye.repository.BookingRepository;
import com.lockkiyajaye.repository.EventRepository;
import com.lockkiyajaye.repository.SeatRepository;
import jakarta.persistence.EntityNotFoundException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.List;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Slf4j
public class AdminService {

    private final EventRepository eventRepository;
    private final SeatRepository seatRepository;
    private final BookingRepository bookingRepository;

    @Transactional
    public Event createEvent(CreateEventRequest request) {
        Event event = new Event();
        event.setName(request.getName());
        event.setVenue(request.getVenue());
        event.setEventTime(request.getEventTime());
        event.setTotalSeats(request.getTotalSeats());
        return eventRepository.save(event);
    }

    @Transactional
    public int createSeats(Long eventId, CreateSeatsRequest request) {
        Event event = eventRepository.findById(eventId).orElseThrow(() -> new EntityNotFoundException("Event not found"));

        int count = request.getCount();
        for (int i = 1; i <= count; i++) {
            Seat seat = new Seat();
            seat.setEvent(event);
            seat.setSeatNumber(String.valueOf(i));
            seat.setStatus(Seat.SeatStatus.AVAILABLE);
            seat.setVersion(0L);
            seatRepository.save(seat);
        }
        return count;
    }

    @Transactional(readOnly = true)
    public List<BookingResponse> getBookingsForEvent(Long eventId) {
        return bookingRepository.findAllByEvent_Id(eventId)
            .stream()
            .map(b -> BookingResponse.builder()
                .bookingId(b.getId())
                .status(b.getStatus().name())
                .message("Booking retrieved.")
                .waitlistPosition(null)
                .idempotencyKey(b.getIdempotencyKey())
                .build()
            )
            .collect(Collectors.toList());
    }
}

