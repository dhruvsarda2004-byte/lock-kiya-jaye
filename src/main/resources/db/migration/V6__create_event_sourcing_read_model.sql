-- Audit log for all domain events
CREATE TABLE domain_event_log (
    id BIGSERIAL PRIMARY KEY,
    event_id VARCHAR(255) UNIQUE NOT NULL,
    event_type VARCHAR(255) NOT NULL,
    payload JSONB NOT NULL,
    occurred_at TIMESTAMPTZ NOT NULL,
    created_at TIMESTAMPTZ DEFAULT NOW()
);

-- CQRS read model for booking queries
CREATE TABLE booking_summary (
    id BIGSERIAL PRIMARY KEY,
    seat_id BIGINT NOT NULL,
    user_id BIGINT NOT NULL,
    status VARCHAR(50) NOT NULL,
    membership_tier VARCHAR(50) NOT NULL,
    last_updated TIMESTAMPTZ NOT NULL
);

-- Per-seat audit trail
CREATE TABLE seat_event_history (
    id BIGSERIAL PRIMARY KEY,
    seat_id BIGINT NOT NULL,
    event_type VARCHAR(100) NOT NULL,
    from_status VARCHAR(50) NOT NULL,
    to_status VARCHAR(50) NOT NULL,
    user_id BIGINT,
    occurred_at TIMESTAMPTZ NOT NULL
);

-- Indexes for performance
CREATE INDEX idx_domain_event_occurred_at ON domain_event_log (occurred_at);
CREATE INDEX idx_booking_summary_seat_id ON booking_summary (seat_id);
CREATE INDEX idx_booking_summary_user_id ON booking_summary (user_id);
CREATE INDEX idx_seat_history_seat_id ON seat_event_history (seat_id);
CREATE INDEX idx_seat_history_occurred_at ON seat_event_history (occurred_at);
