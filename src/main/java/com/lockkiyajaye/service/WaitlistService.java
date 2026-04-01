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

    private final RedisTemplate<String, String> redisTemplate;
    private final com.lockkiyajaye.repository.WaitlistEntryRepository waitlistEntryRepository;
    private final CommitRevealService commitRevealService;

    private String waitlistKey(Long eventId) {
        return "waitlist:event:" + eventId;
    }

    private String processingKey(Long eventId, Long userId) {
        return "processing:event:" + eventId + ":" + userId;
    }

    @Transactional
    public WaitlistResponse addToWaitlist(Long userId, Long eventId, Long seatId, User.MembershipTier tier) {
        LocalDateTime nowUtc = LocalDateTime.now(ZoneOffset.UTC);

        Optional<WaitlistEntry> existing = waitlistEntryRepository.findByUser_IdAndEvent_Id(userId, eventId);
        LocalDateTime requestedAt = existing.map(WaitlistEntry::getRequestedAt).orElse(nowUtc);

        long baseScore = (tier == User.MembershipTier.VIP) ? 0 : 100_000;
        long requestedAtMillis = requestedAt.toInstant(ZoneOffset.UTC).toEpochMilli();
        double score = baseScore + requestedAtMillis;

        String key = waitlistKey(eventId);
        redisTemplate.opsForZSet().add(key, userId.toString(), score);

        // Upsert durable waitlist history. Keep requested_at stable on conflicts.
        waitlistEntryRepository.upsertWaitlistEntry(
            userId,
            eventId,
            requestedAt,
            WaitlistEntry.WaitlistStatus.WAITING.name()
        );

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
        return rank.intValue() + 1;
    }

    public String atomicPopTopUser(Long eventId) {
        String key = waitlistKey(eventId);
        // Returns null when the ZSET is empty.
        org.springframework.data.redis.core.ZSetOperations.TypedTuple<String> popped =
            redisTemplate.opsForZSet().popMin(key);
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

