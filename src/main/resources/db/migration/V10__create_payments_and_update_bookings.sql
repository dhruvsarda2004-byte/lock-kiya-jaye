CREATE TYPE payment_status AS ENUM ('CREATED', 'PAID', 'FAILED', 'REFUNDED');

ALTER TABLE seats ADD COLUMN price_paise INTEGER NOT NULL DEFAULT 249900;

-- Set variable pricing based on position (assumes 20 seats per event: 1-5 row A, 6-10 row B, 11-15 row C, 16-20 row D)
UPDATE seats SET price_paise = 400000 WHERE CAST(seat_number AS INTEGER) BETWEEN 1 AND 5;
UPDATE seats SET price_paise = 300000 WHERE CAST(seat_number AS INTEGER) BETWEEN 6 AND 10;
UPDATE seats SET price_paise = 200000 WHERE CAST(seat_number AS INTEGER) BETWEEN 11 AND 15;
UPDATE seats SET price_paise = 100000 WHERE CAST(seat_number AS INTEGER) BETWEEN 16 AND 20;

ALTER TYPE booking_status ADD VALUE 'PENDING_PAYMENT';
ALTER TYPE booking_status ADD VALUE 'PAYMENT_FAILED';

CREATE TABLE payments (
    id              BIGSERIAL PRIMARY KEY,
    booking_id      BIGINT NOT NULL REFERENCES bookings(id),
    razorpay_order_id   VARCHAR(255) NOT NULL UNIQUE,
    razorpay_payment_id VARCHAR(255),
    razorpay_signature  VARCHAR(512),
    amount_paise    INTEGER NOT NULL,
    currency        VARCHAR(3) NOT NULL DEFAULT 'INR',
    status          payment_status NOT NULL DEFAULT 'CREATED',
    created_at      TIMESTAMP WITHOUT TIME ZONE NOT NULL,
    paid_at         TIMESTAMP WITHOUT TIME ZONE,
    CONSTRAINT uq_payments_razorpay_order UNIQUE (razorpay_order_id)
);
