package com.lockkiyajaye;

import com.lockkiyajaye.dto.RevealResult;
import com.lockkiyajaye.dto.VerificationResult;
import com.lockkiyajaye.dto.WaitlistResponse;
import com.lockkiyajaye.entity.Event;
import com.lockkiyajaye.entity.Seat;
import com.lockkiyajaye.entity.User;
import com.lockkiyajaye.repository.EventRepository;
import com.lockkiyajaye.repository.SeatRepository;
import com.lockkiyajaye.repository.UserRepository;
import com.lockkiyajaye.service.CommitRevealService;
import com.lockkiyajaye.service.WaitlistService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.KafkaContainer;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDateTime;
import java.util.HexFormat;

import static org.assertj.core.api.Assertions.assertThat;

@Testcontainers
@SpringBootTest(classes = LockkiyajayeApplication.class)
@Import(TestSecurityConfig.class)
public class CommitRevealIntegrationTest extends TestBase {

    @Container
    @SuppressWarnings("resource")
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>(DockerImageName.parse("postgres:16-alpine"))
        .withDatabaseName("lockkiyajaye")
        .withUsername("lock")
        .withPassword("lock");

    @Container
    @SuppressWarnings("resource")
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
    private WaitlistService waitlistService;

    @Autowired
    private CommitRevealService commitRevealService;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private EventRepository eventRepository;

    @Autowired
    private SeatRepository seatRepository;

    @Test
    void testFairQueueVerification() throws Exception {
        // Seed initial data: User, Event, Seat
        User user = new User();
        user.setMembershipTier(User.MembershipTier.VIP);
        user = userRepository.save(user);
        Long userId = user.getId();

        Event event = new Event();
        event.setName("Fair Test Event");
        event.setVenue("Crypto Arena");
        event.setEventTime(LocalDateTime.now().plusHours(1));
        event.setTotalSeats(10);
        event = eventRepository.save(event);
        Long eventId = event.getId();

        Seat seat = new Seat();
        seat.setEvent(event);
        seat.setSeatNumber("A1");
        seat.setStatus(Seat.SeatStatus.AVAILABLE);
        seat.setVersion(0L);
        seat = seatRepository.save(seat);
        Long seatId = seat.getId();

        // 1. Join waitlist and capture tokens
        WaitlistResponse wr = waitlistService.addToWaitlist(userId, eventId, seatId, user.getMembershipTier());
        String positionToken = wr.positionToken();
        String commitmentHash = wr.commitmentHash();

        // Proves that the server issued a token to the user as proof of their position.
        assertThat(positionToken).isNotNull();
        // Proves the token is 64 hex characters (SHA-256 length).
        assertThat(positionToken).hasSize(64);
        // Proves the server has committed to a secret before the user can see it.
        assertThat(commitmentHash).isNotNull();

        // 2. Initial verification (pre-reveal)
        VerificationResult initialVerify = commitRevealService.verifyPosition(userId, seatId, positionToken);
        // Proves that the user's token matches the server's record even before the secret is revealed.
        assertThat(initialVerify.valid()).isTrue();
        // Proves the secret is still hidden at this stage.
        assertThat(initialVerify.revealed()).isFalse();
        long queueScore = initialVerify.queueScore();

        // 3. Reveal the secret
        RevealResult reveal = commitRevealService.revealSecret(seatId);
        String serverSecret = reveal.serverSecret();
        // Proves that the revealed commitment hash matches the one given to the user initially.
        assertThat(reveal.commitmentHash()).isEqualTo(commitmentHash);

        // 4. Cryptographic proof: Commitment Integrity
        // Proves the server secret hashes to the commitment hash.
        // This confirms the server cannot change the secret after join-time to manipulate outcomes.
        assertThat(sha256(serverSecret)).isEqualTo(commitmentHash);

        // 5. Cryptographic proof: Position Integrity
        // Proves the position token was generated using the userId, seatId, queueScore, and the secret.
        // This confirms the queue position was fixed and non-tamperable once the secret was committed.
        String manualExpectedToken = sha256(userId + ":" + seatId + ":" + queueScore + ":" + serverSecret);
        assertThat(manualExpectedToken).isEqualTo(positionToken);

        // 6. Final verification (post-reveal)
        VerificationResult postRevealVerify = commitRevealService.verifyPosition(userId, seatId, positionToken);
        // Proves that the position remains valid after the cryptographic parameters are public.
        assertThat(postRevealVerify.valid()).isTrue();
        // Proves that the system correctly identifies the revealed state.
        assertThat(postRevealVerify.revealed()).isTrue();
    }

    private String sha256(String input) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] encodedhash = digest.digest(input.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(encodedhash);
        } catch (NoSuchAlgorithmException e) {
            throw new RuntimeException("SHA-256 algorithm not found", e);
        }
    }
}
