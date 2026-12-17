-- Operators that also sell on their own website or counter.
--  1. Seat quota: buses.app_seats lists the seats sold on RideBooking (NULL = every seat). Other seats of new trips
--     start BLOCKED with blocked_by = 'QUOTA' (kept by the operator).
--  2. Seats sold outside: the operator (portal) or its website (Partner API) blocks a free seat with
--     blocked_by = 'OUTSIDE' and an optional outside_ref (their booking number). They can release it again.
--     Seats blocked because their trip was cancelled keep blocked_by NULL and can never be released.
--  3. Partner API keys: one operator, many keys; only a SHA-256 hash is stored, the key is shown once.
-- Rollback: DROP TABLE operator_api_keys; ALTER TABLE trip_seats DROP COLUMN blocked_by, DROP COLUMN outside_ref;
--           ALTER TABLE buses DROP COLUMN app_seats; ALTER TABLE bus_trips DROP COLUMN external_ref;
ALTER TABLE buses ADD COLUMN app_seats TEXT;
ALTER TABLE trip_seats ADD COLUMN blocked_by VARCHAR(10);
ALTER TABLE trip_seats ADD COLUMN outside_ref VARCHAR(60);
ALTER TABLE bus_trips ADD COLUMN external_ref VARCHAR(60);

CREATE TABLE operator_api_keys (
    id           BIGSERIAL PRIMARY KEY,
    operator_id  BIGINT       NOT NULL REFERENCES bus_operators(id),
    name         VARCHAR(60)  NOT NULL,
    key_prefix   VARCHAR(12)  NOT NULL,
    key_hash     VARCHAR(64)  NOT NULL UNIQUE,
    created_by   BIGINT,
    created_at   TIMESTAMPTZ  NOT NULL DEFAULT now(),
    last_used_at TIMESTAMPTZ,
    revoked_at   TIMESTAMPTZ
);
CREATE INDEX idx_operator_api_keys_operator ON operator_api_keys(operator_id);
