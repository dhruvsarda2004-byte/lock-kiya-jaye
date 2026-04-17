package com.lockkiyajaye.service;

import com.lockkiyajaye.dto.CreateOrderResponse;
import com.lockkiyajaye.dto.PaymentResponse;
import com.lockkiyajaye.dto.PaymentVerificationRequest;
import com.lockkiyajaye.dto.SeatStatusMessage;
import com.lockkiyajaye.entity.Booking;
import com.lockkiyajaye.entity.Payment;
import com.lockkiyajaye.entity.Seat;
import com.lockkiyajaye.events.BookingCreatedEvent;
import com.lockkiyajaye.events.PaymentCompletedEvent;
import com.lockkiyajaye.events.SeatStatusChangedEvent;
import com.lockkiyajaye.repository.BookingRepository;
import com.lockkiyajaye.repository.PaymentRepository;
import com.lockkiyajaye.repository.SeatRepository;
import com.razorpay.Order;
import com.razorpay.RazorpayClient;
import com.razorpay.RazorpayException;
import com.razorpay.Utils;
import jakarta.persistence.EntityNotFoundException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.json.JSONObject;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
public class PaymentService {

    private final RazorpayClient razorpayClient;
    private final PaymentRepository paymentRepository;
    private final BookingRepository bookingRepository;
    private final SeatRepository seatRepository;
    private final DomainEventPublisher domainEventPublisher;
    private final SeatStatusBroadcaster broadcaster;

    @Value("${razorpay.key-secret}")
    private String razorpayKeySecret;

    @Value("${razorpay.key-id}")
    private String razorpayKeyId;

    @Value("${app.payment.expiry-minutes:10}")
    private int paymentExpiryMinutes;

    @Transactional
    public CreateOrderResponse createOrder(Long bookingId) {
        Booking booking = bookingRepository.findById(bookingId)
                .orElseThrow(() -> new EntityNotFoundException("Booking not found"));

        if (booking.getStatus() != Booking.BookingStatus.PENDING_PAYMENT) {
            throw new IllegalStateException("Booking is not in PENDING_PAYMENT state");
        }

        Seat seat = booking.getSeat();
        int amountPaise = seat.getPricePaise();

        try {
            JSONObject orderRequest = new JSONObject();
            orderRequest.put("amount", amountPaise);
            orderRequest.put("currency", "INR");
            orderRequest.put("receipt", "txn_" + bookingId);

            Order order = razorpayClient.orders.create(orderRequest);
            String razorpayOrderId = order.get("id");

            Payment payment = new Payment();
            payment.setBooking(booking);
            payment.setRazorpayOrderId(razorpayOrderId);
            payment.setAmountPaise(amountPaise);
            payment.setCurrency("INR");
            payment.setStatus(Payment.PaymentStatus.CREATED);
            payment.setCreatedAt(LocalDateTime.now(ZoneOffset.UTC));

            paymentRepository.save(payment);

            return new CreateOrderResponse(
                    bookingId,
                    razorpayOrderId,
                    amountPaise,
                    "INR",
                    razorpayKeyId,
                    "CREATED"
            );
        } catch (RazorpayException e) {
            log.error("Failed to create Razorpay order for booking {}", bookingId, e);
            throw new RuntimeException("Payment gateway error", e);
        }
    }

    @Transactional
    public PaymentResponse verifyAndConfirmPayment(PaymentVerificationRequest req) {
        Payment payment = paymentRepository.findByRazorpayOrderId(req.razorpayOrderId())
                .orElseThrow(() -> new EntityNotFoundException("Payment not found"));

        if (payment.getStatus() == Payment.PaymentStatus.PAID) {
            return new PaymentResponse(payment.getBooking().getId(), "PAID", "Payment already verified");
        }

        Booking booking = payment.getBooking();
        Seat seat = booking.getSeat();

        try {
            JSONObject options = new JSONObject();
            options.put("razorpay_order_id", req.razorpayOrderId());
            options.put("razorpay_payment_id", req.razorpayPaymentId());
            options.put("razorpay_signature", req.razorpaySignature());

            boolean isValid = Utils.verifyPaymentSignature(options, razorpayKeySecret);

            if (isValid) {
                payment.setRazorpayPaymentId(req.razorpayPaymentId());
                payment.setRazorpaySignature(req.razorpaySignature());
                payment.setStatus(Payment.PaymentStatus.PAID);
                payment.setPaidAt(LocalDateTime.now(ZoneOffset.UTC));
                paymentRepository.save(payment);

                booking.setStatus(Booking.BookingStatus.CONFIRMED);
                bookingRepository.save(booking);

                seat.setStatus(Seat.SeatStatus.BOOKED);
                seatRepository.save(seat);

                TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                    @Override
                    public void afterCommit() {
                        broadcaster.broadcastSeatUpdate(new SeatStatusMessage(
                                seat.getId(), booking.getEvent().getId(), null, "BOOKED", booking.getUser().getId(), seat.getPricePaise(), Instant.now()
                        ));

                        domainEventPublisher.publish(new BookingCreatedEvent(
                                UUID.randomUUID().toString(), booking.getEvent().getId(), seat.getId(), booking.getUser().getId(),
                                booking.getUser().getMembershipTier().name(), booking.getIdempotencyKey(), Instant.now()
                        ));

                        domainEventPublisher.publish(new SeatStatusChangedEvent(
                                UUID.randomUUID().toString(), booking.getEvent().getId(), seat.getId(), "HELD", "BOOKED", Instant.now()
                        ));

                        domainEventPublisher.publish(new PaymentCompletedEvent(
                                UUID.randomUUID().toString(), booking.getEvent().getId(), booking.getId(), seat.getId(), booking.getUser().getId(),
                                req.razorpayPaymentId(), payment.getAmountPaise(), Instant.now()
                        ));
                    }
                });

                return new PaymentResponse(booking.getId(), "CONFIRMED", "Payment successful and booking confirmed.");
            } else {
                payment.setStatus(Payment.PaymentStatus.FAILED);
                paymentRepository.save(payment);
                
                booking.setStatus(Booking.BookingStatus.PAYMENT_FAILED);
                bookingRepository.save(booking);
                
                seat.setStatus(Seat.SeatStatus.AVAILABLE);
                seatRepository.save(seat);
                
                TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                    @Override
                    public void afterCommit() {
                        broadcaster.broadcastSeatUpdate(new SeatStatusMessage(
                                seat.getId(), booking.getEvent().getId(), null, "AVAILABLE", null, seat.getPricePaise(), Instant.now()
                        ));
                    }
                });

                return new PaymentResponse(booking.getId(), "FAILED", "Invalid payment signature.");
            }
        } catch (RazorpayException e) {
            log.error("Signature verification failed for order {}", req.razorpayOrderId(), e);
            throw new RuntimeException("Signature verification error", e);
        }
    }

    @Scheduled(fixedDelay = 60000) // Run every 60 seconds
    @Transactional
    public void expireStalePayments() {
        LocalDateTime expiryTime = LocalDateTime.now(ZoneOffset.UTC).minusMinutes(paymentExpiryMinutes);
        
        List<Booking> pendingBookings = bookingRepository.findAll().stream()
                .filter(b -> b.getStatus() == Booking.BookingStatus.PENDING_PAYMENT)
                .filter(b -> b.getBookedAt().isBefore(expiryTime))
                .toList();

        for (Booking booking : pendingBookings) {
            log.info("Expiring stale pending booking {}", booking.getId());
            
            booking.setStatus(Booking.BookingStatus.PAYMENT_FAILED);
            bookingRepository.save(booking);

            Seat seat = booking.getSeat();
            seat.setStatus(Seat.SeatStatus.AVAILABLE);
            seatRepository.save(seat);

            paymentRepository.findByBookingId(booking.getId()).ifPresent(payment -> {
                if (payment.getStatus() == Payment.PaymentStatus.CREATED) {
                    payment.setStatus(Payment.PaymentStatus.FAILED);
                    paymentRepository.save(payment);
                }
            });

            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    broadcaster.broadcastSeatUpdate(new SeatStatusMessage(
                            seat.getId(), booking.getEvent().getId(), null, "AVAILABLE", null, seat.getPricePaise(), Instant.now()
                    ));
                }
            });
        }
    }
}
