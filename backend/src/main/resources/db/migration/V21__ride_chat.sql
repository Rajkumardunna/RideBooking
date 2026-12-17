-- In-ride chat between the customer and the driver of a LocalRide (text only, kept for support/safety review).
-- Messages can be sent only while the ride is ACCEPTED, ARRIVED or STARTED; both participants can read them.
-- Rollback: DROP TABLE ride_messages;
CREATE TABLE ride_messages (
    id             BIGSERIAL PRIMARY KEY,
    ride_id        BIGINT       NOT NULL REFERENCES local_rides(id),
    sender_user_id BIGINT       NOT NULL,
    sender_role    VARCHAR(10)  NOT NULL,           -- CUSTOMER | DRIVER
    body           VARCHAR(500) NOT NULL,
    created_at     TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE INDEX idx_ride_messages ON ride_messages(ride_id, id);
