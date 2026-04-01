package com.lockkiyajaye.concurrency;

import com.lockkiyajaye.dto.BookingRequest;
import com.lockkiyajaye.dto.BookingResponse;
import com.lockkiyajaye.entity.Booking;
import com.lockkiyajaye.entity.Seat;
import com.lockkiyajaye.entity.User;
import com.lockkiyajaye.entity.WaitlistEntry;
import com.lockkiyajaye.repository.BookingRepository;
import com.lockkiyajaye.repository.SeatRepository;
import com.lockkiyajaye.repository.UserRepository;
import com.lockkiyajaye.repository.EventRepository;
import com.lockkiyajaye.repository.WaitlistEntryRepository;
import com.lockkiyajaye.service.BookingService;
import com.lockkiyajaye.LockkiyajayeApplication;
import com.lockkiyajaye.TestBase;
import com.lockkiyajaye.TestSecurityConfig;
import jakarta.persistence.OptimisticLockException;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.KafkaContainer;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.fail;

@Testcontainers
@SpringBootTest(classes = LockkiyajayeApplication.class)
@Import(TestSecurityConfig.class)
public class ConcurrencyTest extends TestBase {

    @Container
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>(DockerImageName.parse("postgres:16-alpine"))
        .withDatabaseName("lockkiyajaye")
        .withUsername("lock")
        .withPassword("lock");

    @Container
    static KafkaContainer kafka = new KafkaContainer(DockerImageName.parse("confluentinc/cp-kafka:7.6.1"));

    @Container
    static GenericContainer<?> redis = new GenericContainer<>(DockerImageName.parse("redis:7.2-alpine"))
        .withExposedPorts(6379);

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
    private BookingService bookingService;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private EventRepository eventRepository;

    @Autowired
    private SeatRepository seatRepository;

    @Autowired
    private BookingRepository bookingRepository;

    @Autowired
    private WaitlistEntryRepository waitlistEntryRepository;

    @Test
    void concurrentLastSeatOnlyOneBooking() throws Exception {
        // Seed initial data: 1 seat, 50 users.
        int userCount = 50;

        List<User> users = new ArrayList<>(userCount);
        for (int i = 0; i < userCount; i++) {
            User user = new User();
            user.setMembershipTier((i % 2 == 0) ? User.MembershipTier.VIP : User.MembershipTier.NORMAL);
            users.add(userRepository.save(user));
        }

        com.lockkiyajaye.entity.Event event = new com.lockkiyajaye.entity.Event();
        event.setName("test-event");
        event.setVenue("test-venue");
        event.setEventTime(java.time.LocalDateTime.now().plusMinutes(10));
        event.setTotalSeats(1);
        event = eventRepository.save(event);

        Seat seat = new Seat();
        seat.setEvent(event);
        seat.setSeatNumber("1");
        seat.setStatus(Seat.SeatStatus.AVAILABLE);
        seat.setVersion(0L);
        seat = seatRepository.save(seat);

        Long eventId = event.getId();
        Long seatId = seat.getId();

        ExecutorService executor = Executors.newFixedThreadPool(userCount);
        CountDownLatch startLatch = new CountDownLatch(1);
        List<Future<BookingResponse>> futures = new ArrayList<>(userCount);

        for (User user : users) {
            final Long uid = user.getId();
            BookingRequest req = new BookingRequest(
                eventId,
                seatId,
                "idem:" + UUID.randomUUID()
            );

            futures.add(executor.submit(() -> {
                startLatch.await();
                return bookingService.bookSeat(req, uid);
            }));
        }

        startLatch.countDown();

        for (Future<BookingResponse> f : futures) {
            try {
                f.get(30, TimeUnit.SECONDS);
            } catch (ExecutionException ex) {
                Throwable cause = ex.getCause();
                if (cause instanceof OptimisticLockException || cause instanceof ObjectOptimisticLockingFailureException) {
                    fail("OptimisticLockException propagated out of service layer");
                }
                throw ex;
            }
        }

        executor.shutdown();
        assertThat(executor.awaitTermination(5, TimeUnit.SECONDS)).isTrue();

        long confirmedBookings = bookingRepository.countBySeat_IdAndStatus(seatId, Booking.BookingStatus.CONFIRMED);
        long waitingEntries = waitlistEntryRepository.countByEvent_IdAndStatus(eventId, WaitlistEntry.WaitlistStatus.WAITING);

        Seat updatedSeat = seatRepository.findById(seatId).orElseThrow();

        assertThat(confirmedBookings).isEqualTo(1);
        assertThat(waitingEntries).isEqualTo(49);
        assertThat(updatedSeat.getStatus()).isEqualTo(Seat.SeatStatus.BOOKED);
    }
}

