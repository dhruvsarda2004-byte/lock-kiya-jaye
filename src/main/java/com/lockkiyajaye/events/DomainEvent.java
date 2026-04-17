package com.lockkiyajaye.events;

import com.fasterxml.jackson.annotation.JsonSubTypes;
import com.fasterxml.jackson.annotation.JsonTypeInfo;

/**
 * Common sealed interface for all domain events in the system.
 * Enables polymorphic deserialization using Jackson.
 */
@JsonTypeInfo(
    use = JsonTypeInfo.Id.NAME,
    include = JsonTypeInfo.As.PROPERTY,
    property = "type"
)
@JsonSubTypes({
    @JsonSubTypes.Type(value = BookingCreatedEvent.class, name = "BookingCreated"),
    @JsonSubTypes.Type(value = BookingCancelledEvent.class, name = "BookingCancelled"),
    @JsonSubTypes.Type(value = SeatStatusChangedEvent.class, name = "SeatStatusChanged"),
    @JsonSubTypes.Type(value = WaitlistJoinedEvent.class, name = "WaitlistJoined"),
    @JsonSubTypes.Type(value = WaitlistPromotedEvent.class, name = "WaitlistPromoted"),
    @JsonSubTypes.Type(value = PaymentCompletedEvent.class, name = "PaymentCompleted")
})
public sealed interface DomainEvent permits 
    BookingCreatedEvent, 
    BookingCancelledEvent, 
    SeatStatusChangedEvent, 
    WaitlistJoinedEvent, 
    WaitlistPromotedEvent,
    PaymentCompletedEvent {
    
    /**
     * Unique identifier for the event message (UUID).
     */
    String messageId();

    /**
     * Timestamp when the event occurred.
     */
    java.time.Instant occurredAt();
}
