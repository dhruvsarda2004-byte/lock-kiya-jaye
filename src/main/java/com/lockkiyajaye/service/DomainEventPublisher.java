package com.lockkiyajaye.service;

import com.lockkiyajaye.events.DomainEvent;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Service;

/**
 * Service responsible for publishing domain events to Kafka.
 * These events form the immutable audit log for the CQRS/Event Sourcing system.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class DomainEventPublisher {

    private final KafkaTemplate<String, DomainEvent> kafkaTemplate;

    @Value("${app.events.topic:domain-events}")
    private String topic;

    /**
     * Publishes a domain event to the Kafka topic.
     * Uses the eventId as the message key to ensure ordered processing within a partition.
     *
     * @param event the domain event to publish
     */
    public void publish(DomainEvent event) {
        String key = event.messageId();
        
        log.debug("Publishing domain event: type={}, messageId={}", 
            event.getClass().getSimpleName(), key);

        kafkaTemplate.send(topic, key, event)
            .whenComplete((result, ex) -> {
                if (ex != null) {
                    log.error("Failed to publish domain event: messageId={}", key, ex);
                } else {
                    log.debug("Successfully published domain event: messageId={} offset={}", 
                        key, result.getRecordMetadata().offset());
                }
            });
    }
}
