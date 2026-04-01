CREATE TYPE seat_status AS ENUM ('AVAILABLE', 'BOOKED', 'LOCKED');

CREATE TABLE seats (
    id BIGSERIAL PRIMARY KEY,
    event_id BIGINT NOT NULL REFERENCES events(id) ON DELETE CASCADE,
    seat_number VARCHAR(64) NOT NULL,
    status seat_status NOT NULL DEFAULT 'AVAILABLE',
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT uq_event_seat_number UNIQUE (event_id, seat_number) 
);

CREATE INDEX idx_seats_event_id ON seats(event_id);

