package com.lockkiyajaye.repository;

import com.lockkiyajaye.entity.WaitlistEntry;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.Optional;

public interface WaitlistEntryRepository extends JpaRepository<WaitlistEntry, Long> {

    Optional<WaitlistEntry> findByUser_IdAndEvent_Id(Long userId, Long eventId);

    long countByEvent_IdAndStatus(Long eventId, WaitlistEntry.WaitlistStatus status);

    @Modifying
    @Query(
        value = """
        INSERT INTO waitlist_entries (user_id, event_id, requested_at, status)
        VALUES (:userId, :eventId, :requestedAt, CAST(:status AS waitlist_status))
        ON CONFLICT (user_id, event_id) DO UPDATE
        SET status = CASE
            WHEN waitlist_entries.status = 'PROMOTED' THEN waitlist_entries.status
            ELSE EXCLUDED.status
        END
        """,
        nativeQuery = true
    )
    int upsertWaitlistEntry(
        @Param("userId") Long userId,
        @Param("eventId") Long eventId,
        @Param("requestedAt") LocalDateTime requestedAt,
        @Param("status") String status
    );

    @Modifying
    @Query("update WaitlistEntry w set w.status = :status where w.user.id = :userId and w.event.id = :eventId")
    int updateStatus(
        @Param("userId") Long userId,
        @Param("eventId") Long eventId,
        @Param("status") WaitlistEntry.WaitlistStatus status
    );
}

