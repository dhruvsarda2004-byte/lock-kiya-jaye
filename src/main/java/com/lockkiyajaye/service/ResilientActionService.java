package com.lockkiyajaye.service;

import com.lockkiyajaye.dto.SeatReleasedEvent;
import com.lockkiyajaye.dto.WaitlistResponse;
import com.lockkiyajaye.entity.User;
import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Lazy;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.Optional;
import java.util.concurrent.TimeUnit;

@Service
@Slf4j
public class ResilientActionService {

    private final RedisTemplate<String, String> redisTemplate;
    private final KafkaTemplate<String, SeatReleasedEvent> seatReleasedKafkaTemplate;
    private final WaitlistService waitlistService;
    private final BookingService bookingService;

    public ResilientActionService(
            RedisTemplate<String, String> redisTemplate,
            KafkaTemplate<String, SeatReleasedEvent> seatReleasedKafkaTemplate,
            WaitlistService waitlistService,
            @Lazy BookingService bookingService) {
        this.redisTemplate = redisTemplate;
        this.seatReleasedKafkaTemplate = seatReleasedKafkaTemplate;
        this.waitlistService = waitlistService;
        this.bookingService = bookingService;
    }

    // --- Redis: Idempotency ---

    @CircuitBreaker(name = "redisBreaker", fallbackMethod = "idempotencyGetFallback")
    public Optional<String> resilientGetCachedResponse(String key) {
        return Optional.ofNullable(redisTemplate.opsForValue().get(key));
    }

    public Optional<String> idempotencyGetFallback(String key, Throwable t) {
        log.warn("Redis unavailable for idempotency READ for key: {}. Error: {}", key, t.getMessage());
        return Optional.empty();
    }

    @CircuitBreaker(name = "redisBreaker", fallbackMethod = "idempotencySetFallback")
    public void resilientSetIdempotency(String key, String value, long ttlHours) {
        redisTemplate.opsForValue().set(key, value, ttlHours, TimeUnit.HOURS);
    }

    public void idempotencySetFallback(String key, String value, long ttlHours, Throwable t) {
        log.warn("Idempotency write skipped for key: {}, duplicate risk elevated. Error: {}", key, t.getMessage());
    }

    @CircuitBreaker(name = "redisBreaker", fallbackMethod = "idempotencySetIfAbsentFallback")
    public Boolean resilientSetIdempotencyIfAbsent(String key, String value, long ttlHours) {
        return redisTemplate.opsForValue().setIfAbsent(key, value, ttlHours, TimeUnit.HOURS);
    }

    public Boolean idempotencySetIfAbsentFallback(String key, String value, long ttlHours, Throwable t) {
        log.warn("Idempotency write (IfAbsent) skipped for key: {}, duplicate risk elevated. Error: {}", key, t.getMessage());
        return true; // Allow proceeding
    }

    // --- Redis: Waitlist ---

    @CircuitBreaker(name = "redisBreaker", fallbackMethod = "waitlistFallback")
    public WaitlistResponse resilientAddToWaitlist(Long userId, Long eventId, Long seatId, User.MembershipTier tier) {
        return waitlistService.addToWaitlist(userId, eventId, seatId, tier);
    }

    public WaitlistResponse waitlistFallback(Long userId, Long eventId, Long seatId, User.MembershipTier tier, Throwable t) {
        log.error("Redis unavailable for waitlist ADD for user: {} event: {}. Error: {}", userId, eventId, t.getMessage());
        return new WaitlistResponse("WAITLIST_UNAVAILABLE", null);
    }

    // --- Kafka: Seat Release ---

    @CircuitBreaker(name = "kafkaBreaker", fallbackMethod = "kafkaFallback")
    public void resilientPublishSeatReleased(String topic, String key, SeatReleasedEvent event) {
        seatReleasedKafkaTemplate.send(topic, key, event);
    }

    public void kafkaFallback(String topic, String key, SeatReleasedEvent event, Throwable t) {
        log.warn("Kafka unavailable for seat-released event. Falling back to synchronous promotion for seat: {}. Error: {}", 
            event.getSeatId(), t.getMessage());
        
        try {
            // Attempt a synchronous promotion from the waitlist directly.
            // Wrap in try-catch to avoid failing if Redis is ALSO down.
            String nextUserIdStr = waitlistService.atomicPopTopUser(event.getEventId());
            if (nextUserIdStr != null) {
                Long nextUserId = Long.parseLong(nextUserIdStr);
                log.info("Synchronous fallback promotion: promoting user {} for seat {}", nextUserId, event.getSeatId());
                bookingService.tryPromoteFromWaitlist(nextUserId, event.getSeatId(), event.getEventId());
            } else {
                log.info("Sync fallback promotion: No users in waitlist for event {}", event.getEventId());
            }
        } catch (Exception e) {
            log.error("Critical failure: Both Kafka and Redis (Waitlist) appear to be down. Promotion failed for seat: {}", 
                event.getSeatId(), e);
        }
    }
}
