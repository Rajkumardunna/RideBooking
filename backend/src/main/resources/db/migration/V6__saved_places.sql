-- Customer saved places (Home, Work, ...) for quick pickup and drop selection. Additive only.
CREATE TABLE IF NOT EXISTS saved_places (
    id          BIGSERIAL PRIMARY KEY,
    user_id     BIGINT       NOT NULL REFERENCES users(id),
    label       VARCHAR(40)  NOT NULL,
    address     VARCHAR(300) NOT NULL,
    latitude    DOUBLE PRECISION NOT NULL,
    longitude   DOUBLE PRECISION NOT NULL,
    created_at  TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS idx_saved_places_user ON saved_places(user_id);

