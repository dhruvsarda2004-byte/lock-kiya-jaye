package com.lockkiyajaye.websocket;

import com.lockkiyajaye.LockkiyajayeApplication;
import com.lockkiyajaye.dto.BookingRequest;
import com.lockkiyajaye.dto.SeatStatusMessage;
import com.lockkiyajaye.entity.Event;
import com.lockkiyajaye.entity.Seat;
import com.lockkiyajaye.entity.User;
import com.lockkiyajaye.repository.EventRepository;
import com.lockkiyajaye.repository.SeatRepository;
import com.lockkiyajaye.repository.UserRepository;
import com.lockkiyajaye.service.BookingService;
import com.lockkiyajaye.TestBase;
import com.lockkiyajaye.TestSecurityConfig;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import org.springframework.messaging.converter.MappingJackson2MessageConverter;
import org.springframework.messaging.simp.stomp.StompFrameHandler;
import org.springframework.messaging.simp.stomp.StompHeaders;
import org.springframework.messaging.simp.stomp.StompSession;
import org.springframework.messaging.simp.stomp.StompSessionHandlerAdapter;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.web.socket.WebSocketHttpHeaders;
import org.springframework.web.socket.client.standard.StandardWebSocketClient;
import org.springframework.web.socket.messaging.WebSocketStompClient;
import org.springframework.web.socket.sockjs.client.SockJsClient;
import org.springframework.web.socket.sockjs.client.Transport;
import org.springframework.web.socket.sockjs.client.WebSocketTransport;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.KafkaContainer;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

import java.lang.reflect.Type;
import java.time.LocalDateTime;
import java.util.concurrent.CompletableFuture;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Integration test for WebSocket seat status broadcasting.
 */
@Testcontainers
@SpringBootTest(classes = LockkiyajayeApplication.class, webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(TestSecurityConfig.class)
public class WebSocketIntegrationTest extends TestBase {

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

    @LocalServerPort
    private int port;

    @Autowired
    private BookingService bookingService;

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
        User user = new User();
        user.setMembershipTier(User.MembershipTier.VIP);
        userId = userRepository.save(user).getId();

        Event event = new Event();
        event.setName("WS Test Event");
        event.setVenue("WS Venue");
        event.setEventTime(LocalDateTime.now().plusHours(1));
        event.setTotalSeats(10);
        eventId = eventRepository.save(event).getId();

        Seat seat = new Seat();
        seat.setEvent(event);
        seat.setSeatNumber("WS-1");
        seat.setStatus(Seat.SeatStatus.AVAILABLE);
        seat.setVersion(0L);
        seatId = seatRepository.save(seat).getId();
    }

    @Test
    void testSeatStatusBroadcast() throws Exception {
        // Given
        BlockingQueue<SeatStatusMessage> blockingQueue = new LinkedBlockingQueue<>();
        
        List<Transport> transports = List.of(new WebSocketTransport(new StandardWebSocketClient()));
        WebSocketStompClient stompClient = new WebSocketStompClient(new SockJsClient(transports));
        MappingJackson2MessageConverter converter = new MappingJackson2MessageConverter();
        converter.setObjectMapper(new ObjectMapper().registerModule(new JavaTimeModule()));
        stompClient.setMessageConverter(converter);

        String url = "ws://localhost:" + port + "/ws";
        StompHeaders connectHeaders = new StompHeaders();
        connectHeaders.set("Authorization", "Bearer " + getTestJwt(userId));
        
        CompletableFuture<StompSession> sessionFuture = stompClient.connectAsync(url, (WebSocketHttpHeaders) null, connectHeaders, new StompSessionHandlerAdapter() {
            @Override
            public void handleException(StompSession session, org.springframework.messaging.simp.stomp.StompCommand command, StompHeaders headers, byte[] payload, Throwable exception) {
                exception.printStackTrace();
            }
        });
        StompSession session = sessionFuture.get(10, TimeUnit.SECONDS);

        session.subscribe("/topic/seats/" + eventId, new StompFrameHandler() {
            @Override
            public Type getPayloadType(StompHeaders headers) {
                return SeatStatusMessage.class;
            }

            @Override
            public void handleFrame(StompHeaders headers, Object payload) {
                blockingQueue.add((SeatStatusMessage) payload);
            }
        });

        // When
        BookingRequest request = new BookingRequest(eventId, seatId, UUID.randomUUID().toString());
        bookingService.bookSeat(request, userId);

        // Then
        SeatStatusMessage receivedMessage = blockingQueue.poll(5, TimeUnit.SECONDS);
        
        assertThat(receivedMessage).isNotNull();
        assertThat(receivedMessage.seatId()).isEqualTo(seatId);
        assertThat(receivedMessage.eventId()).isEqualTo(eventId);
        assertThat(receivedMessage.status()).isEqualTo("BOOKED");
    }
}
