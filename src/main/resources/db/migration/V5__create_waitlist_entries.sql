CREATE TYPE waitlist_status AS ENUM ('WAITING', 'PROMOTED', 'EXPIRED');

CREATE TABLE waitlist_entries (
    id BIGSERIAL PRIMARY KEY,
    user_id BIGINT NOT NULL REFERENCES users(id),
    event_id BIGINT NOT NULL REFERENCES events(id),
    requested_at TIMESTAMP WITHOUT TIME ZONE NOT NULL,
    status waitlist_status NOT NULL,
    CONSTRAINT uq_waitlist_user_event UNIQUE (user_id, event_id)
);

CREATE INDEX idx_waitlist_event_id ON waitlist_entries(event_id);

