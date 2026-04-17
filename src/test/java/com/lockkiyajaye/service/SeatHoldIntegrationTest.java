package com.lockkiyajaye.service;

import com.lockkiyajaye.LockkiyajayeApplication;
import com.lockkiyajaye.TestBase;
import com.lockkiyajaye.dto.SeatReleasedEvent;
import com.lockkiyajaye.entity.Event;
import com.lockkiyajaye.entity.Seat;
import com.lockkiyajaye.entity.User;
import com.lockkiyajaye.repository.EventRepository;
import com.lockkiyajaye.repository.SeatRepository;
import com.lockkiyajaye.repository.UserRepository;
import org.awaitility.Awaitility;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.KafkaContainer;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

@Testcontainers
@SpringBootTest(classes = LockkiyajayeApplication.class, properties = {
    "app.hold.ttl-seconds=3",
    "spring.kafka.consumer.auto-offset-reset=earliest"
})
public class SeatHoldIntegrationTest extends TestBase {

    @Container
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>(DockerImageName.parse("postgres:16-alpine"))
        .withDatabaseName("lockkiyajaye")
        .withUsername("lock")
        .withPassword("lock");

    @Container
    static KafkaContainer kafka = new KafkaContainer(DockerImageName.parse("confluentinc/cp-kafka:7.6.1"));

    @Container
    static GenericContainer<?> redis = new GenericContainer<>(DockerImageName.parse("redis:7.2-alpine"))
        .withExposedPorts(6379)
        .withCommand("redis-server", "--notify-keyspace-events", "Ex");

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
    private SeatHoldService seatHoldService;

    @Autowired
    private SeatRepository seatRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private EventRepository eventRepository;

    @Autowired
    private TestSeatReleasedListener testListener;

    @Test
    void testSeatHoldExpirationAndRelease() throws Exception {
        // 1. Setup Data
        User user = new User();
        user.setMembershipTier(User.MembershipTier.NORMAL);
        user = userRepository.save(user);

        Event event = new Event();
        event.setName("Hold Test Event");
        event.setVenue("Test Venue");
        event.setEventTime(LocalDateTime.now().plusHours(1));
        event.setTotalSeats(10);
        event = eventRepository.save(event);

        Seat seat = new Seat();
        seat.setEvent(event);
        seat.setSeatNumber("H1");
        seat.setStatus(Seat.SeatStatus.AVAILABLE);
        seat.setPricePaise(1000);
        seat.setVersion(0L);
        seat = seatRepository.save(seat);

        Long seatId = seat.getId();
        Long userId = user.getId();

        // 2. Create Hold
        seatHoldService.createHold(userId, seatId);

        // Verify HELD status
        Seat heldSeat = seatRepository.findById(seatId).orElseThrow();
        assertThat(heldSeat.getStatus()).isEqualTo(Seat.SeatStatus.HELD);

        // 3. Wait for Expiration (using Awaitility)
        // Since TTL is 3s, it should expire shortly after.
        
        Awaitility.await()
            .atMost(10, TimeUnit.SECONDS)
            .pollInterval(Duration.ofMillis(500))
            .untilAsserted(() -> {
                Seat releasedSeat = seatRepository.findById(seatId).orElseThrow();
                assertThat(releasedSeat.getStatus()).isEqualTo(Seat.SeatStatus.AVAILABLE);
            });

        // 4. Assert Kafka event was published
        SeatReleasedEvent capturedEvent = testListener.getEvents().poll(5, TimeUnit.SECONDS);
        assertThat(capturedEvent).isNotNull();
        assertThat(capturedEvent.getSeatId()).isEqualTo(seatId);
        assertThat(capturedEvent.getEventId()).isEqualTo(event.getId());
    }

    @Component
    public static class TestSeatReleasedListener {
        private final BlockingQueue<SeatReleasedEvent> events = new LinkedBlockingQueue<>();

        @KafkaListener(topics = "${app.kafka.topic.seat-released}", groupId = "test-group")
        public void listen(SeatReleasedEvent event) {
            events.add(event);
        }

        public BlockingQueue<SeatReleasedEvent> getEvents() {
            return events;
        }
    }
}
