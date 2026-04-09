package com.lockkiyajaye.repository;

import com.lockkiyajaye.entity.Seat;
import org.springframework.data.jpa.repository.Lock;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface SeatRepository extends JpaRepository<Seat, Long> {

    @Lock(LockModeType.OPTIMISTIC)
    @Query("select s from Seat s where s.id = :seatId")
    Optional<Seat> findByIdOptimistic(@Param("seatId") Long seatId);

    List<Seat> findByEvent_IdOrderByIdAsc(Long eventId);
}

