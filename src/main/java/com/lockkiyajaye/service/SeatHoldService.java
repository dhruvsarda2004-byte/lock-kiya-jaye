package com.lockkiyajaye.service;

import com.lockkiyajaye.dto.SeatReleasedEvent;
import com.lockkiyajaye.dto.SeatStatusMessage;
import com.lockkiyajaye.entity.Seat;
import com.lockkiyajaye.repository.SeatRepository;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Lazy;
import org.springframework.data.redis.connection.Message;
import org.springframework.data.redis.connection.MessageListener;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.listener.PatternTopic;
import org.springframework.data.redis.listener.RedisMessageListenerContainer;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.concurrent.TimeUnit;

@Service
@RequiredArgsConstructor
@Slf4j
public class SeatHoldService {

    private final SeatRepository seatRepository;
    private final RedisTemplate<String, String> redisTemplate;
    private final RedisMessageListenerContainer redisMessageListenerContainer;
    private final ResilientActionService resilientActionService;
    private final SeatStatusBroadcaster broadcaster;

    @Lazy
    @Autowired
    private SeatHoldService self; // Self-injection to ensure internal calls respect @Transactional proxy

    @Value("${app.hold.ttl-seconds:600}")
    private long holdTtlSeconds;

    @Value("${spring.data.redis.database:0}")
    private int redisDatabaseIndex;

    @Value("${app.kafka.topic.seat-released}")
    private String seatReleasedTopic;

    private static final String HOLD_KEY_PREFIX = "hold:";

    @PostConstruct
    public void registerExpirationListener() {
        String topic = "__keyevent@" + redisDatabaseIndex + "__:expired";
        redisMessageListenerContainer.addMessageListener(new RedisKeyExpirationListener(), new PatternTopic(topic));
        log.info("Registered Redis expiration listener on topic: {}", topic);
    }

    @Transactional
    public void createHold(Long userId, Long seatId) {
        Seat seat = seatRepository.findByIdOptimistic(seatId)
                .orElseThrow(() -> new IllegalArgumentException("Seat not found"));

        if (seat.getStatus() != Seat.SeatStatus.AVAILABLE) {
            throw new IllegalStateException("Seat is not AVAILABLE, current status: " + seat.getStatus());
        }

        seat.setStatus(Seat.SeatStatus.HELD);
        seatRepository.saveAndFlush(seat);

        String redisKey = HOLD_KEY_PREFIX + seatId + ":" + userId;
        redisTemplate.opsForValue().set(redisKey, "HELD", holdTtlSeconds, TimeUnit.SECONDS);
        log.info("Created hold for seat {} and user {} with TTL {}s", seatId, userId, holdTtlSeconds);
    }

    @Transactional
    public void confirmHold(Long userId, Long seatId) {
        String redisKey = HOLD_KEY_PREFIX + seatId + ":" + userId;
        String val = redisTemplate.opsForValue().get(redisKey);
        
        if (val == null) {
            throw new IllegalStateException("Hold has expired or does not exist for this user.");
        }

        Seat seat = seatRepository.findByIdOptimistic(seatId)
                .orElseThrow(() -> new IllegalArgumentException("Seat not found"));

        if (seat.getStatus() != Seat.SeatStatus.HELD) {
            throw new IllegalStateException("Seat is not in HELD status.");
        }

        seat.setStatus(Seat.SeatStatus.BOOKED);
        seatRepository.saveAndFlush(seat);

        redisTemplate.delete(redisKey);
        log.info("Confirmed hold for seat {} and user {}", seatId, userId);
    }

    private class RedisKeyExpirationListener implements MessageListener {
        @Override
        public void onMessage(Message message, byte[] pattern) {
            String expiredKey = message.toString();
            if (expiredKey.startsWith(HOLD_KEY_PREFIX)) {
                log.info("Detected Redis hold expiration for key: {}", expiredKey);
                // key format: hold:{seatId}:{userId}
                String[] parts = expiredKey.split(":");
                if (parts.length >= 3) {
                    try {
                        Long seatId = Long.parseLong(parts[1]);
                        // Must call via injected 'self' to ensure internal @Transactional proxy works
                        self.releaseSeat(seatId);
                    } catch (NumberFormatException e) {
                        log.warn("Failed to parse seatId from expired key: {}", expiredKey);
                    }
                }
            }
        }
    }

    @Transactional
    public void releaseSeat(Long seatId) {
        Seat seat = seatRepository.findByIdOptimistic(seatId).orElse(null);
        if (seat != null && seat.getStatus() == Seat.SeatStatus.HELD) {
            seat.setStatus(Seat.SeatStatus.AVAILABLE);
            seatRepository.saveAndFlush(seat);
            log.info("Seat {} released back to AVAILABLE pool due to hold expiration", seatId);

            // Notify UI immediately that the seat is now green (AVAILABLE)
            broadcaster.broadcastSeatUpdate(new SeatStatusMessage(
                seatId, 
                seat.getEvent().getId(), 
                null, 
                "AVAILABLE", 
                null, 
                seat.getPricePaise(), 
                Instant.now()
            ));

            SeatReleasedEvent event = new SeatReleasedEvent(
                seat.getEvent().getId(),
                seatId,
                Instant.now()
            );
            resilientActionService.resilientPublishSeatReleased(seatReleasedTopic, seatId.toString(), event);
        }
    }
}
