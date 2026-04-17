package com.lockkiyajaye.service;

import com.lockkiyajaye.entity.Seat;
import com.lockkiyajaye.entity.User;
import com.lockkiyajaye.events.DomainEvent;
import com.lockkiyajaye.events.WaitlistPromotedEvent;
import com.lockkiyajaye.repository.SeatRepository;
import com.lockkiyajaye.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
@Slf4j
public class NotificationService {

    private final EmailService emailService;
    private final UserRepository userRepository;
    private final SeatRepository seatRepository;

    @KafkaListener(
        topics = "${app.events.topic:domain-events}",
        groupId = "${spring.kafka.consumer.group-id:notification-group}",
        containerFactory = "domainEventKafkaListenerContainerFactory"
    )
    public void handleDomainEvent(DomainEvent event) {
        if (event instanceof WaitlistPromotedEvent promotedEvent) {
            handleWaitlistPromotion(promotedEvent);
        }
    }

    private void handleWaitlistPromotion(WaitlistPromotedEvent event) {
        log.info("Processing notification for waitlist promotion: userId={}, seatId={}", event.userId(), event.seatId());

        User user = userRepository.findById(event.userId()).orElse(null);
        if (user == null || user.getEmail() == null) {
            log.warn("Cannot send promotion email: user not found or email missing for userId={}", event.userId());
            return;
        }

        Seat seat = seatRepository.findById(event.seatId()).orElse(null);
        String seatInfo = (seat != null) ? "Seat " + seat.getSeatNumber() : "your requested seat";
        String eventName = (seat != null && seat.getEvent() != null) ? seat.getEvent().getName() : "the event";

        String subject = "Good news! You've been promoted from the waitlist!";
        String body = String.format(
                "Hello %s,\n\n" +
                "Great news! A spot has opened up for '%s'.\n" +
                "We have held %s for you. \n\n" +
                "Please log in to the system and complete your payment within the next 10 minutes to secure your booking.\n\n" +
                "Thank you,\n" +
                "Lock Kiya Jaye Team",
                user.getName() != null ? user.getName() : "Ticket Fan",
                eventName,
                seatInfo
        );

        emailService.sendEmail(user.getEmail(), subject, body);
    }
}
