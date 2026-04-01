package com.lockkiyajaye.security;

import com.lockkiyajaye.TestBase;
import com.lockkiyajaye.TestSecurityConfig;
import com.lockkiyajaye.entity.Booking;
import com.lockkiyajaye.entity.Event;
import com.lockkiyajaye.entity.Seat;
import com.lockkiyajaye.entity.User;
import com.lockkiyajaye.repository.BookingRepository;
import com.lockkiyajaye.repository.EventRepository;
import com.lockkiyajaye.repository.SeatRepository;
import com.lockkiyajaye.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.KafkaContainer;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

import java.time.LocalDateTime;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@Testcontainers
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestSecurityConfig.class)
public class SecurityIntegrationTest extends TestBase {

    @Container
    @SuppressWarnings("resource")
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>(DockerImageName.parse("postgres:16-alpine"))
        .withDatabaseName("lockkiyajaye")
        .withUsername("lock")
        .withPassword("lock");

    @Container
    static KafkaContainer kafka = new KafkaContainer(DockerImageName.parse("confluentinc/cp-kafka:7.6.1"));

    @Container
    @SuppressWarnings("resource")
    static GenericContainer<?> redis = new GenericContainer<>(DockerImageName.parse("redis:7.2-alpine")).withExposedPorts(6379);

    @DynamicPropertySource
    static void registerProps(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", postgres::getJdbcUrl);
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);
        registry.add("spring.kafka.bootstrap-servers", kafka::getBootstrapServers);
        registry.add("spring.data.redis.host", redis::getHost);
        registry.add("spring.data.redis.port", () -> redis.getMappedPort(6379));
    }

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private BookingRepository bookingRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private EventRepository eventRepository;

    @Autowired
    private SeatRepository seatRepository;

    @Test
    void testUnauthorizedCancellationForbidden() throws Exception {
        // 1. Setup: Create Owner (User 1) and Attacker (User 2)
        User owner = new User();
        owner.setMembershipTier(User.MembershipTier.NORMAL);
        userRepository.save(owner);
        
        User attacker = new User();
        attacker.setMembershipTier(User.MembershipTier.NORMAL);
        attacker = userRepository.save(attacker);
        Long attackerId = attacker.getId();

        Event event = new Event();
        event.setName("Security Test Event");
        event.setVenue("Test Arena");
        event.setEventTime(LocalDateTime.now().plusHours(1));
        event.setTotalSeats(10);
        event = eventRepository.save(event);

        Seat seat = new Seat();
        seat.setEvent(event);
        seat.setSeatNumber("S1");
        seat.setStatus(Seat.SeatStatus.BOOKED);
        seat.setVersion(0L);
        seat = seatRepository.save(seat);

        Booking booking = new Booking();
        booking.setUser(owner);
        booking.setEvent(event);
        booking.setSeat(seat);
        booking.setBookedAt(LocalDateTime.now());
        booking.setIdempotencyKey("security-test-" + java.util.UUID.randomUUID());
        booking.setStatus(Booking.BookingStatus.CONFIRMED);
        booking = bookingRepository.save(booking);

        // 2. Act & Assert: Attempt to cancel User 1's booking using User 2's token
        String attackerJwt = getTestJwt(attackerId);

        mockMvc.perform(delete("/api/bookings/" + booking.getId())
                .header("Authorization", "Bearer " + attackerJwt))
                .andExpect(status().isForbidden()); // 403 Forbidden because ownership check fails
    }
}
