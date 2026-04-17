package com.lockkiyajaye.service;

import com.lockkiyajaye.entity.User;
import com.lockkiyajaye.entity.WaitlistEntry;
import com.lockkiyajaye.dto.WaitlistResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.concurrent.TimeUnit;

@Service
@RequiredArgsConstructor
@Slf4j
public class WaitlistService {

    private final RedisTemplate<String, String> redisTemplate; // redis
    private final com.lockkiyajaye.repository.WaitlistEntryRepository waitlistEntryRepository;
    private final CommitRevealService commitRevealService;
    private final io.micrometer.core.instrument.MeterRegistry meterRegistry;
    private final com.lockkiyajaye.repository.EventRepository eventRepository;

    private final java.util.concurrent.ConcurrentHashMap<Long, Boolean> registeredGauges = new java.util.concurrent.ConcurrentHashMap<>();

    @jakarta.annotation.PostConstruct
    public void initGauges() {
        eventRepository.findAll().forEach(event -> ensureGaugeRegistered(event.getId()));
    }

    private void ensureGaugeRegistered(Long eventId) {
        if (registeredGauges.putIfAbsent(eventId, true) == null) {
            io.micrometer.core.instrument.Gauge.builder("waitlist.depth", this, s -> {
                String key = s.waitlistKey(eventId);
                Long size = s.redisTemplate.opsForZSet().zCard(key);
                return size == null ? 0 : size.doubleValue();
            }).tag("event", String.valueOf(eventId))
              .register(meterRegistry);
        }
    }

    private String waitlistKey(Long eventId) {
        return "waitlist:event:" + eventId;
    }

    private String processingKey(Long eventId, Long userId) {
        return "processing:event:" + eventId + ":" + userId;
    }

    @Transactional
    public WaitlistResponse addToWaitlist(Long userId, Long eventId, Long seatId, User.MembershipTier tier) {
        ensureGaugeRegistered(eventId);

        LocalDateTime nowUtc = LocalDateTime.now(ZoneOffset.UTC);

        Optional<WaitlistEntry> existing = waitlistEntryRepository.findByUser_IdAndEvent_Id(userId, eventId); // checks if the user was already in the waitlist or not 
        LocalDateTime requestedAt = existing.map(WaitlistEntry::getRequestedAt).orElse(nowUtc);

        long baseScore = (tier == User.MembershipTier.VIP) ? 0 : 100_000; // vip gets lower base score and regular user gets higher base score (100000)
        long requestedAtMillis = requestedAt.toInstant(ZoneOffset.UTC).toEpochMilli();
        double score = baseScore + requestedAtMillis;

        String key = waitlistKey(eventId);
        redisTemplate.opsForZSet().add(key, userId.toString(), score);

        // Upsert durable waitlist history. Keep requested_at stable on conflicts.
        waitlistEntryRepository.upsertWaitlistEntry(
                userId,
                eventId,
                requestedAt,
                WaitlistEntry.WaitlistStatus.WAITING.name());

        String commitmentHash = null;
        String positionToken = null;
        if (seatId != null) {
            commitmentHash = commitRevealService.generateCommitment(seatId);
            positionToken = commitRevealService.generatePositionToken(userId, seatId, (long) score);
        }

        return new WaitlistResponse(positionToken, commitmentHash);
    }

    public Integer getQueuePosition(Long userId, Long eventId) {
        String key = waitlistKey(eventId);
        Long rank = redisTemplate.opsForZSet().rank(key, userId.toString());
        if (rank == null) {
            return null;
        }
        return rank.intValue() + 1; // asks redis for the rank and then adds 1 because reddis ranks are 0 indexed 
        // because this uses reddis , this is very fast 
    }

    public String atomicPopTopUser(Long eventId) {
        String key = waitlistKey(eventId);
        // Returns null when the ZSET is empty.
        org.springframework.data.redis.core.ZSetOperations.TypedTuple<String> popped = redisTemplate.opsForZSet()
                .popMin(key); // Redis popMin makes this Atomic: Because Redis is single-threaded, it processes popMin as one single, uninterruptible action.
        return popped == null ? null : popped.getValue();
    }

    public void setProcessingState(Long eventId, Long userId, long ttlSeconds) {
        String key = processingKey(eventId, userId);
        redisTemplate.opsForValue().set(key, "PROCESSING", ttlSeconds, TimeUnit.SECONDS);
    }

    public void clearProcessingState(Long eventId, Long userId) {
        String key = processingKey(eventId, userId);
        redisTemplate.delete(key);
    }
}
