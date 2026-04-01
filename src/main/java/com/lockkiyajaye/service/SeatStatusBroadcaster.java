package com.lockkiyajaye.service;

import com.lockkiyajaye.dto.SeatStatusMessage;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Service;

/**
 * Service to broadcast seat status updates to WebSocket clients.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class SeatStatusBroadcaster {

    private final SimpMessagingTemplate messagingTemplate;

    /**
     * Broadcasts a seat status update to the topic /topic/seats/{eventId}.
     *
     * @param message the seat status message to broadcast
     */
    public void broadcastSeatUpdate(SeatStatusMessage message) {
        String destination = "/topic/seats/" + message.eventId();
        log.info("Broadcasting seat update to {}: seatId={}, status={}", destination, message.seatId(), message.status());
        messagingTemplate.convertAndSend(destination, message);
    }
}
