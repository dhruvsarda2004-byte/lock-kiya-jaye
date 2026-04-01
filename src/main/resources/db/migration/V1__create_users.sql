CREATE TYPE membership_tier AS ENUM ('NORMAL', 'VIP');

CREATE TABLE users (
    id BIGSERIAL PRIMARY KEY,
    membership_tier membership_tier NOT NULL
);

