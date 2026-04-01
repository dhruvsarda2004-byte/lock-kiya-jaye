package com.lockkiyajaye.repository;

import com.lockkiyajaye.entity.Booking;
import com.lockkiyajaye.entity.Seat;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;

public interface BookingRepository extends JpaRepository<Booking, Long> {

    long countBySeat_IdAndStatus(Long seatId, Booking.BookingStatus status);

    boolean existsByUser_IdAndEvent_IdAndStatus(Long userId, Long eventId, Booking.BookingStatus status);

    Optional<Booking> findByUser_IdAndEvent_IdAndStatus(Long userId, Long eventId, Booking.BookingStatus status);

    List<Booking> findAllByEvent_Id(Long eventId);

    List<Booking> findAllByEvent_IdAndStatus(Long eventId, Booking.BookingStatus status);
}

