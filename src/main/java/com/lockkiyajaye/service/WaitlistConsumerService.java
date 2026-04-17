package com.lockkiyajaye.service;

import com.lockkiyajaye.dto.SeatReleasedEvent;
import com.lockkiyajaye.entity.Booking;
import com.lockkiyajaye.entity.Seat;
import com.lockkiyajaye.entity.User;
import com.lockkiyajaye.entity.WaitlistEntry;
import com.lockkiyajaye.repository.BookingRepository;
import com.lockkiyajaye.repository.SeatRepository;
import com.lockkiyajaye.repository.UserRepository;
import com.lockkiyajaye.repository.WaitlistEntryRepository;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.support.Acknowledgment;
import org.springframework.stereotype.Service;

import java.util.Set;
import java.util.UUID;
import java.time.Instant;
import com.lockkiyajaye.events.*;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import static com.lockkiyajaye.service.BookingService.PromotionAttemptResult.*;

@Service
@RequiredArgsConstructor
@Slf4j
public class WaitlistConsumerService {

    private final WaitlistService waitlistService;
    private final BookingService bookingService;

    private final WaitlistEntryRepository waitlistEntryRepository;
    private final BookingRepository bookingRepository;
    private final UserRepository userRepository;
    private final SeatRepository seatRepository;
    private final RedisTemplate<String, String> redisTemplate;
    private final DomainEventPublisher domainEventPublisher;

    @Value("${app.waitlist.processing-ttl-seconds}")
    private long processingTtlSeconds;

    @Value("${app.waitlist.max-retry-cap}")
    private int maxRetryCap;

    @PostConstruct
    public void recoverOrphanProcessingStates() {
        String pattern = "processing:event:*";
        Set<String> keys = redisTemplate.keys(pattern);
        if (keys == null || keys.isEmpty()) {
            return;
        }

        for (String key : keys) {
            // processing:event:{eventId}:{userId}
            String[] parts = key.split(":");
            if (parts.length < 4) {
                continue;
            }

            try {
                Long eventId = Long.parseLong(parts[2]);
                Long userId = Long.parseLong(parts[3]);

                boolean confirmed = bookingRepository.existsByUser_IdAndEvent_IdAndStatus(
                    userId,
                    eventId,
                    Booking.BookingStatus.CONFIRMED
                );

                if (confirmed) {
                    waitlistService.clearProcessingState(eventId, userId);
                    continue;
                }

                User user = userRepository.findById(userId).orElse(null);
                if (user == null) {
                    waitlistService.clearProcessingState(eventId, userId);
                    continue;
                }

                log.info("Recovering orphan waitlist promotion: eventId={}, userId={}", eventId, userId);
                waitlistService.addToWaitlist(userId, eventId, null, user.getMembershipTier());
                waitlistService.clearProcessingState(eventId, userId);
            } catch (Exception e) {
                log.warn("Failed to recover processing key={}", key, e);
            }
        }
    }

    @Transactional
    @KafkaListener(
        topics = "${app.kafka.topic.seat-released}",
        groupId = "${app.kafka.consumer.group-id}",
        containerFactory = "kafkaListenerContainerFactory"
    )
    public void onSeatReleased(SeatReleasedEvent event, Acknowledgment acknowledgment) {
        Long eventId = event.getEventId();
        Long seatId = event.getSeatId();

        // Safety: if the seat is no longer available, the promotion is already handled elsewhere.
        Seat seat = seatRepository.findByIdOptimistic(seatId).orElse(null);
        if (seat == null || seat.getStatus() != Seat.SeatStatus.AVAILABLE) {
            log.info("Seat not AVAILABLE (or missing). Acking seat.released: seatId={}, status={}", seatId,
                seat == null ? null : seat.getStatus());
            acknowledgment.acknowledge();
            return;
        }

        int attempts = 0;
        while (attempts < maxRetryCap) {
            String userIdStr = waitlistService.atomicPopTopUser(eventId);
            if (userIdStr == null) {
                acknowledgment.acknowledge();
                return;
            }

            Long userId = Long.parseLong(userIdStr);
            waitlistService.setProcessingState(eventId, userId, processingTtlSeconds);

            BookingService.PromotionAttemptResult result = bookingService.tryPromoteFromWaitlist(userId, seatId, eventId);

            waitlistService.clearProcessingState(eventId, userId);

            if (result == SUCCESS) {
                waitlistEntryRepository.updateStatus(userId, eventId, WaitlistEntry.WaitlistStatus.PROMOTED);
                
                TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                    @Override
                    public void afterCommit() {
                        domainEventPublisher.publish(new WaitlistPromotedEvent(
                            UUID.randomUUID().toString(), eventId, seatId, userId, Instant.now()
                        ));
                        domainEventPublisher.publish(new SeatStatusChangedEvent(
                            UUID.randomUUID().toString(), eventId, seatId, "AVAILABLE", "BOOKED", Instant.now()
                        ));
                    }
                });

                acknowledgment.acknowledge();
                return;
            }

            // User was removed from Redis ZSET by ZPOPMIN. Re-add to avoid losing them.
            User user = userRepository.getReferenceById(userId);
            waitlistService.addToWaitlist(userId, eventId, seatId, user.getMembershipTier());

            if (result == SEAT_NOT_AVAILABLE) {
                acknowledgment.acknowledge();
                return;
            }

            attempts++;
        }

        log.error("Promotion retry cap reached. eventId={}, seatId={}, attempts={}", eventId, seatId, attempts);
        // Intentionally do not ack to allow Kafka retry based on consumer configuration.
    }
}

