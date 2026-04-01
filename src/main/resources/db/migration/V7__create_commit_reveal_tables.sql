CREATE TABLE queue_commitments (
    id BIGSERIAL PRIMARY KEY,
    seat_id BIGINT UNIQUE NOT NULL,
    commitment_hash VARCHAR(255) NOT NULL,
    server_secret VARCHAR(255),
    revealed BOOLEAN DEFAULT FALSE,
    created_at TIMESTAMPTZ DEFAULT NOW(),
    revealed_at TIMESTAMPTZ
);

CREATE INDEX idx_queue_commitments_seat_id ON queue_commitments(seat_id);

CREATE TABLE waitlist_position_tokens (
    id BIGSERIAL PRIMARY KEY,
    user_id BIGINT NOT NULL,
    seat_id BIGINT NOT NULL,
    position_token VARCHAR(255) NOT NULL,
    queue_score BIGINT NOT NULL,
    joined_at TIMESTAMPTZ NOT NULL,
    verified BOOLEAN DEFAULT FALSE,
    UNIQUE (user_id, seat_id)
);

CREATE INDEX idx_waitlist_position_tokens_seat_id ON waitlist_position_tokens(seat_id);
