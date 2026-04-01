CREATE TYPE booking_status AS ENUM ('CONFIRMED', 'CANCELLED');

CREATE TABLE bookings (
    id BIGSERIAL PRIMARY KEY,
    user_id BIGINT NOT NULL REFERENCES users(id),
    seat_id BIGINT NOT NULL REFERENCES seats(id),
    event_id BIGINT NOT NULL REFERENCES events(id),
    booked_at TIMESTAMP WITHOUT TIME ZONE NOT NULL,
    status booking_status NOT NULL,
    idempotency_key VARCHAR(255) NOT NULL,
    CONSTRAINT uq_bookings_idempotency_key UNIQUE (idempotency_key)
);

CREATE INDEX idx_bookings_seat_id ON bookings(seat_id);
CREATE INDEX idx_bookings_event_id ON bookings(event_id);

