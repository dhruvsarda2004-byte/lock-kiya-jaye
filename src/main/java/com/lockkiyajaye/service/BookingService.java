package com.lockkiyajaye.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.lockkiyajaye.dto.BookingRequest;
import com.lockkiyajaye.dto.BookingResponse;
import com.lockkiyajaye.dto.WaitlistResponse;
import com.lockkiyajaye.entity.Booking;
import com.lockkiyajaye.entity.Seat;
import com.lockkiyajaye.entity.User;
import com.lockkiyajaye.exception.SeatUnavailableException;
import com.lockkiyajaye.repository.BookingRepository;
import com.lockkiyajaye.repository.EventRepository;
import com.lockkiyajaye.repository.SeatRepository;
import com.lockkiyajaye.repository.UserRepository;
import jakarta.persistence.EntityNotFoundException;
import jakarta.persistence.OptimisticLockException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.data.redis.core.RedisTemplate;
import com.lockkiyajaye.dto.SeatStatusMessage;
import com.lockkiyajaye.events.*;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Instant;
import java.util.UUID;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.concurrent.TimeUnit;

@Service
@RequiredArgsConstructor
@Slf4j // this is for logging
public class BookingService {

    private final RedisTemplate<String, String> redisTemplate; // java tool to talk to redis
    private final ObjectMapper objectMapper; // converts java into json and stores in redis , then json to java for read
                                             // back
    private final MeterRegistry meterRegistry;

    private final UserRepository userRepository;
    private final SeatRepository seatRepository;
    private final EventRepository eventRepository;
    private final BookingRepository bookingRepository;
    private final WaitlistService waitlistService;
    private final SeatStatusBroadcaster broadcaster;
    private final DomainEventPublisher domainEventPublisher; // send events to kafka
    private final SeatBookingAttempt seatBookingAttempt;
    private final PaymentService paymentService;
    private final ResilientActionService resilientActionService;

    @org.springframework.beans.factory.annotation.Value("${app.idempotency.ttl-hours}")
    private long idempotencyTtlHours;

    private String idempotencyRedisKey(String idempotencyKey) { // creating the idempotency key, adds the prefix
                                                                // "idempotency:" to it because redis is a key -> value
                                                                // pair
        return "idempotency:" + idempotencyKey; // prefix helps organize data
    }

    public BookingResponse bookSeat(BookingRequest request, Long userId) {
        String idempotencyKey = request.getIdempotencyKey(); // extract key from the request
        String redisKey = idempotencyRedisKey(idempotencyKey); // convert it into redis format

        String cached = resilientActionService.resilientGetCachedResponse(redisKey).orElse(null);
        if (cached != null) {
            meterRegistry.counter("idempotency.cache.hit", "type", "hit").increment();
            if ("PROCESSING".equals(cached)) { 
                return BookingResponse.builder()
                        .status("PROCESSING")
                        .message("Request is still processing. Please retry shortly.")
                        .waitlistPosition(null)
                        .bookingId(null)
                        .idempotencyKey(idempotencyKey)
                        .build();
            }
            try {
                return objectMapper.readValue(cached, BookingResponse.class);
            } catch (Exception e) {
                log.warn("Failed to deserialize idempotency cache key={}, value={}", redisKey, cached, e);
            }
        }

        Boolean set = resilientActionService.resilientSetIdempotencyIfAbsent(
                redisKey,
                "PROCESSING",
                idempotencyTtlHours);
        if (set == null || !set) { 
            meterRegistry.counter("idempotency.cache.hit", "type", "hit").increment();
            String existing = resilientActionService.resilientGetCachedResponse(redisKey).orElse(null);
            if ("PROCESSING".equals(existing)) {
                return BookingResponse.builder()
                        .status("PROCESSING")
                        .message("Request is still processing. Please retry shortly.")
                        .waitlistPosition(null)
                        .bookingId(null)
                        .idempotencyKey(idempotencyKey)
                        .build();
            }
            if (existing != null) {
                try {
                    return objectMapper.readValue(existing, BookingResponse.class);
                } catch (Exception e) {
                    log.warn("Failed to deserialize existing idempotency cache key={}", redisKey, e);
                }
            }
        } else {
            meterRegistry.counter("idempotency.cache.hit", "type", "miss").increment();
        }

        Long eventId = request.getEventId();
        Long seatId = request.getSeatId();

        User user = userRepository.findById(userId).orElseThrow(() -> new EntityNotFoundException("User not found"));
        Seat seat = seatRepository.findById(seatId).orElseThrow(() -> new EntityNotFoundException("Seat not found"));

        try {
            if (seat.getStatus() != Seat.SeatStatus.AVAILABLE) {
                return cacheWaitlistedAndReturn(user, eventId, userId, seatId, redisKey, idempotencyKey); // go to the
                                                                                                          // waitlist
            }

            Booking booked = seatBookingAttempt.tryBook(userId, seatId, eventId, idempotencyKey);
            if (booked == null) {
                // Seat was taken between our check and the inner transaction
                return cacheWaitlistedAndReturn(user, eventId, userId, seatId, redisKey, idempotencyKey);
            }
            // Generate Razorpay Order
            com.lockkiyajaye.dto.CreateOrderResponse orderRes = paymentService.createOrder(booked.getId());

            BookingResponse response = BookingResponse.builder()
                    .bookingId(booked.getId())
                    .status("PENDING_PAYMENT")
                    .message("Seat reserved. Complete payment to confirm.")
                    .waitlistPosition(null)
                    .idempotencyKey(idempotencyKey)
                    .razorpayOrderId(orderRes.razorpayOrderId())
                    .amountPaise(orderRes.amountPaise())
                    .currency(orderRes.currency())
                    .razorpayKeyId(orderRes.razorpayKeyId())
                    .build();

            cacheIdempotencyResponse(redisKey, response);// stores the response in redis for any future requests

            // Broadcast that the seat is now HELD out of the available pool
            broadcaster.broadcastSeatUpdate(new SeatStatusMessage(
                    seatId, eventId, null, "HELD", userId, seat.getPricePaise(), Instant.now())); // websocket
                                                                                                    // boradcast

            domainEventPublisher.publish(new SeatStatusChangedEvent( // kafka event
                    UUID.randomUUID().toString(), eventId, seatId, "AVAILABLE", "HELD", Instant.now()));

            meterRegistry.counter("booking.attempt.total", "result", "success").increment();
            return response;
        } catch (OptimisticLockException | ObjectOptimisticLockingFailureException e) {
            meterRegistry.counter("booking.attempt.total", "result", "locked").increment();
            log.info("Optimistic lock failed for seatId={}, eventId={}, routing to waitlist. {}", seatId, eventId,
                    e.getMessage());
            return cacheWaitlistedAndReturn(user, eventId, userId, seatId, redisKey, idempotencyKey);// if the locking
                                                                                                     // fails we move
                                                                                                     // the request to
                                                                                                     // waitlist
        } catch (DataIntegrityViolationException e) {
            // If the idempotency key already exists, treat it as duplicate of the earlier
            // attempt.
            if (bookingRepository.existsByUser_IdAndEvent_IdAndStatus(userId, eventId,
                    Booking.BookingStatus.CONFIRMED)) {
                Optional<Booking> existing = bookingRepository.findByUser_IdAndEvent_IdAndStatus(
                        userId,
                        eventId,
                        Booking.BookingStatus.CONFIRMED);
                Long bookingId = existing.map(Booking::getId).orElse(null);
                BookingResponse response = BookingResponse.builder()
                        .bookingId(bookingId)
                        .status("DUPLICATE")
                        .message("Duplicate booking request.")
                        .waitlistPosition(null)
                        .idempotencyKey(idempotencyKey)
                        .build();
                meterRegistry.counter("booking.attempt.total", "result", "duplicate").increment();
                cacheIdempotencyResponse(redisKey, response);
                return response;
            }
            throw e;
        }
    }

    private BookingResponse cacheWaitlistedAndReturn(
            User user,
            Long eventId,
            Long userId,
            Long seatId,
            String redisKey,
            String idempotencyKey) {
        meterRegistry.counter("booking.attempt.total", "result", "waitlisted").increment();
        WaitlistResponse wr = resilientActionService.resilientAddToWaitlist(userId, eventId, seatId, user.getMembershipTier());
        
        if ("WAITLIST_UNAVAILABLE".equals(wr.positionToken())) {
            return BookingResponse.builder()
                    .status("waitlist_unavailable")
                    .message("The waitlist service is currently unavailable. Your request has been accepted, but you are not yet waitlisted.")
                    .idempotencyKey(idempotencyKey)
                    .build();
        }

        Integer pos = waitlistService.getQueuePosition(userId, eventId);

        String message = "Seat not available. Added to waitlist. " +
                "Save your positionToken. After the seat is assigned, call GET /api/waitlist/verify to prove your position was fair.";

        BookingResponse waitlisted = BookingResponse.builder()
                .bookingId(null)
                .status("WAITLISTED")
                .message(message)
                .waitlistPosition(pos)
                .positionToken(wr.positionToken())
                .commitmentHash(wr.commitmentHash())
                .idempotencyKey(idempotencyKey)
                .build();

        cacheIdempotencyResponse(redisKey, waitlisted);

        // Event fired directly — addToWaitlist's transaction is already committed
        domainEventPublisher.publish(new WaitlistJoinedEvent( // kafka event published for waitlist 
                UUID.randomUUID().toString(), eventId, seatId, userId, pos, user.getMembershipTier().name(), Instant.now()));

        return waitlisted;
    }

    private void cacheIdempotencyResponse(String redisKey, BookingResponse response) {
        try {
            String payload = objectMapper.writeValueAsString(response);
            resilientActionService.resilientSetIdempotency(redisKey, payload, idempotencyTtlHours);
        } catch (Exception e) {
            log.warn("Failed to prepare idempotency payload for key={}", redisKey, e);
        }
    }

    // bookSeatInTransaction has been extracted to SeatBookingAttempt (REQUIRES_NEW)

    @Transactional
    public PromotionAttemptResult tryPromoteFromWaitlist(Long userId, Long seatId, Long eventId) {
        String promotionIdempotencyKey = "promotion:" + eventId + ":" + seatId + ":" + userId;

        // If we've already promoted this user for this event, just short-circuit.
        if (bookingRepository.existsByUser_IdAndEvent_IdAndStatus(
                userId,
                eventId,
                Booking.BookingStatus.CONFIRMED)) {
            return PromotionAttemptResult.SUCCESS;
        }

        try {
            boolean success = promoteInTransaction(userId, seatId, eventId, promotionIdempotencyKey);
            if (success) {
                TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                    @Override
                    public void afterCommit() {
                        broadcaster.broadcastSeatUpdate(new SeatStatusMessage(
                                seatId, eventId, null, "BOOKED", userId, null, Instant.now()));
                    }
                });
            }
            return success ? PromotionAttemptResult.SUCCESS : PromotionAttemptResult.SEAT_NOT_AVAILABLE;
        } catch (OptimisticLockException | ObjectOptimisticLockingFailureException e) {
            return PromotionAttemptResult.OPTIMISTIC_LOCK_CONFLICT;
        } catch (DataIntegrityViolationException e) {
            // Booking may already exist due to message replay/crash.
            if (bookingRepository.existsByUser_IdAndEvent_IdAndStatus(
                    userId,
                    eventId,
                    Booking.BookingStatus.CONFIRMED)) {
                return PromotionAttemptResult.SUCCESS;
            }
            return PromotionAttemptResult.DUPLICATE;
        }
    }

    // No @Transactional here: called via self-invocation so Spring's proxy won't
    // intercept it.
    // Runs within tryPromoteFromWaitlist()'s transaction.
    protected boolean promoteInTransaction(
            Long userId,
            Long seatId,
            Long eventId,
            String promotionIdempotencyKey) {
        User user = userRepository.getReferenceById(userId);
        Seat seat = seatRepository.findByIdOptimistic(seatId)
                .orElseThrow(() -> new SeatUnavailableException("Seat not found"));

        if (seat.getStatus() != Seat.SeatStatus.AVAILABLE) {
            return false;
        }

        seat.setStatus(Seat.SeatStatus.BOOKED);
        seatRepository.save(seat);

        Booking booking = new Booking();
        booking.setUser(user);
        booking.setSeat(seat);
        booking.setEvent(eventRepository.getReferenceById(eventId));
        booking.setBookedAt(LocalDateTime.now(ZoneOffset.UTC));
        booking.setStatus(Booking.BookingStatus.CONFIRMED);
        booking.setIdempotencyKey(promotionIdempotencyKey);
        bookingRepository.save(booking);

        return true;
    }

    public enum PromotionAttemptResult {
        SUCCESS,
        WAITLISTED,
        OPTIMISTIC_LOCK_CONFLICT,
        SEAT_NOT_AVAILABLE,
        DUPLICATE
    }

    public BookingResponse getBooking(Long bookingId) {
        Booking booking = bookingRepository.findById(bookingId)
                .orElseThrow(() -> new jakarta.persistence.EntityNotFoundException("Booking not found"));
        return BookingResponse.builder()
                .bookingId(booking.getId())
                .status(booking.getStatus().name())
                .message("Booking retrieved.")
                .waitlistPosition(null)
                .idempotencyKey(booking.getIdempotencyKey())
                .build();
    }
}
