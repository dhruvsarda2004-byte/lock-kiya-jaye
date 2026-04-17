package com.lockkiyajaye.service;

import com.lockkiyajaye.LockkiyajayeApplication;
import com.lockkiyajaye.dto.BookingRequest;
import com.lockkiyajaye.dto.BookingResponse;
import com.lockkiyajaye.entity.Event;
import com.lockkiyajaye.entity.Seat;
import com.lockkiyajaye.entity.User;
import com.lockkiyajaye.repository.EventRepository;
import com.lockkiyajaye.repository.SeatRepository;
import com.lockkiyajaye.repository.UserRepository;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.test.context.ActiveProfiles;

import java.time.LocalDateTime;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

@SpringBootTest(classes = LockkiyajayeApplication.class)
@ActiveProfiles("test")
public class ResilienceCircuitBreakerTest {

    @Autowired
    private BookingService bookingService;

    @MockBean
    private RedisTemplate<String, String> redisTemplate;

    @MockBean
    private ValueOperations<String, String> valueOperations;

    @Autowired
    private CircuitBreakerRegistry circuitBreakerRegistry;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private EventRepository eventRepository;

    @Autowired
    private SeatRepository seatRepository;

    private Long userId;
    private Long eventId;
    private Long seatId;

    @BeforeEach
    void setup() {
        // Reset circuit breaker
        CircuitBreaker breaker = circuitBreakerRegistry.circuitBreaker("redisBreaker");
        breaker.reset();

        when(redisTemplate.opsForValue()).thenReturn(valueOperations);

        // Seed some data
        User user = new User();
        user.setMembershipTier(User.MembershipTier.NORMAL);
        user = userRepository.save(user);
        userId = user.getId();

        Event event = new Event();
        event.setName("Resilience Test Event");
        event.setVenue("Venue");
        event.setEventTime(LocalDateTime.now().plusDays(1));
        event.setTotalSeats(100);
        event = eventRepository.save(event);
        eventId = event.getId();

        Seat seat = new Seat();
        seat.setEvent(event);
        seat.setSeatNumber("R1");
        seat.setStatus(Seat.SeatStatus.AVAILABLE);
        seat.setPricePaise(5000);
        seat.setVersion(0L);
        seat = seatRepository.save(seat);
        seatId = seat.getId();
    }

    @Test
    void testRedisDownDoesNotFailBooking() {
        // Mock Redis to fail
        when(valueOperations.get(anyString())).thenThrow(new RedisConnectionFailureException("Redis is down"));
        when(valueOperations.setIfAbsent(anyString(), anyString(), anyLong(), any())).thenThrow(new RedisConnectionFailureException("Redis is down"));

        BookingRequest request = new BookingRequest(eventId, seatId, "idem-" + UUID.randomUUID());

        // Call booking service
        BookingResponse response = bookingService.bookSeat(request, userId);

        // Assert success (graceful degradation)
        assertThat(response.getStatus()).isIn("PENDING_PAYMENT", "PROCESSING");
        
        // Verify that the mock was called
        verify(valueOperations, atLeastOnce()).get(anyString());
    }

    @Test
    void testCircuitBreakerOpensAfterThreshold() {
        CircuitBreaker breaker = circuitBreakerRegistry.circuitBreaker("redisBreaker");
        assertThat(breaker.getState()).isEqualTo(CircuitBreaker.State.CLOSED);

        // Mock Redis to fail
        when(valueOperations.get(anyString())).thenThrow(new RedisConnectionFailureException("Redis is down"));
        when(valueOperations.setIfAbsent(anyString(), anyString(), anyLong(), any())).thenThrow(new RedisConnectionFailureException("Redis is down"));

        BookingRequest request = new BookingRequest(eventId, seatId, "idem-test");

        // Fire 10 requests to reach the sliding window size
        for (int i = 0; i < 10; i++) {
            bookingService.bookSeat(request, userId);
        }

        // Breaker should now be OPEN because failure rate is 100% (threshold is 50%)
        assertThat(breaker.getState()).isEqualTo(CircuitBreaker.State.OPEN);

        // The 11th call should still succeed due to fallback, but shouldn't hit the mock
        reset(valueOperations);
        when(redisTemplate.opsForValue()).thenReturn(valueOperations);
        
        bookingService.bookSeat(request, userId);
        
        // Verify that Redis was NOT called during OPEN state
        verify(valueOperations, never()).get(anyString());
    }
}
