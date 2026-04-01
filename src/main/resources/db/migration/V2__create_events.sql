CREATE TABLE events (
    id BIGSERIAL PRIMARY KEY,
    name VARCHAR(255) NOT NULL,
    venue VARCHAR(255) NOT NULL,
    event_time TIMESTAMP WITHOUT TIME ZONE NOT NULL,
    total_seats INTEGER NOT NULL CHECK (total_seats >= 0)
);

