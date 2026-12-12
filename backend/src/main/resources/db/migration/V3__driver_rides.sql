-- RideBokking V3: drivers, vehicles, verification, subscriptions, earnings, bonuses, settlements,
-- FriendlyRide (carpool), LocalRide (bike/auto/cab), ratings and trip sharing.
-- Locations use DOUBLE PRECISION (degrees). Money is numeric(12,2) rupees.

CREATE TABLE driver_profiles (
    user_id             BIGINT PRIMARY KEY REFERENCES users(id),
    status              VARCHAR(20)  NOT NULL DEFAULT 'DRAFT', -- DRAFT, PENDING, APPROVED, REJECTED, MORE_INFO, SUSPENDED
    city_id             BIGINT REFERENCES cities(id),
    online              BOOLEAN      NOT NULL DEFAULT FALSE,
    current_lat         DOUBLE PRECISION,
    current_lng         DOUBLE PRECISION,
    location_updated_at TIMESTAMPTZ,
    active_vehicle_id   BIGINT,
    rating_avg          NUMERIC(3,2) NOT NULL DEFAULT 0,
    rating_count        INT          NOT NULL DEFAULT 0,
    settlement_cycle    VARCHAR(10)  NOT NULL DEFAULT 'WEEKLY', -- DAILY, WEEKLY, MONTHLY
    localride_blocked   BOOLEAN      NOT NULL DEFAULT FALSE,
    friendlyride_blocked BOOLEAN     NOT NULL DEFAULT FALSE,
    restriction_reason  VARCHAR(500),
    review_note         VARCHAR(500),
    submitted_at        TIMESTAMPTZ,
    approved_at         TIMESTAMPTZ,
    trial_used          BOOLEAN      NOT NULL DEFAULT FALSE,
    created_at          TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at          TIMESTAMPTZ  NOT NULL DEFAULT now(),
    version             INT          NOT NULL DEFAULT 0
);
CREATE INDEX idx_driver_profiles_online ON driver_profiles(status, online);

CREATE TABLE vehicles (
    id                  BIGSERIAL PRIMARY KEY,
    owner_user_id       BIGINT       NOT NULL REFERENCES users(id),
    vehicle_type        VARCHAR(10)  NOT NULL, -- BIKE, AUTO, CAB, CAR
    registration_number VARCHAR(20)  NOT NULL UNIQUE,
    make                VARCHAR(60),
    model               VARCHAR(60),
    color               VARCHAR(30),
    seats               INT          NOT NULL,
    status              VARCHAR(20)  NOT NULL DEFAULT 'PENDING', -- PENDING, APPROVED, REJECTED, MORE_INFO, SUSPENDED
    review_note         VARCHAR(500),
    reviewed_by         BIGINT,
    reviewed_at         TIMESTAMPTZ,
    created_at          TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE INDEX idx_vehicles_owner ON vehicles(owner_user_id);

ALTER TABLE driver_profiles ADD CONSTRAINT fk_driver_active_vehicle FOREIGN KEY (active_vehicle_id) REFERENCES vehicles(id);

CREATE TABLE verification_documents (
    id                  BIGSERIAL PRIMARY KEY,
    owner_type          VARCHAR(10)  NOT NULL, -- DRIVER, VEHICLE
    owner_id            BIGINT       NOT NULL, -- driver user id or vehicle id
    user_id             BIGINT       NOT NULL REFERENCES users(id), -- who uploaded (the driver)
    doc_type            VARCHAR(20)  NOT NULL, -- IDENTITY, DRIVING_LICENCE, VEHICLE_RC, INSURANCE, PERMIT, FITNESS
    doc_number          VARCHAR(60),
    stored_name         VARCHAR(80)  NOT NULL,
    original_name       VARCHAR(150),
    content_type        VARCHAR(40)  NOT NULL,
    file_size           BIGINT       NOT NULL,
    expires_on          DATE,
    status              VARCHAR(20)  NOT NULL DEFAULT 'SUBMITTED', -- SUBMITTED, APPROVED, REJECTED, MORE_INFO, EXPIRED, REPLACED
    review_note         VARCHAR(500),
    reviewed_by         BIGINT,
    reviewed_at         TIMESTAMPTZ,
    expiry_alert_sent_at TIMESTAMPTZ,
    created_at          TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE INDEX idx_docs_owner ON verification_documents(owner_type, owner_id);

CREATE TABLE subscription_plans (
    id             BIGSERIAL PRIMARY KEY,
    vehicle_type   VARCHAR(10)   NOT NULL,
    name           VARCHAR(80)   NOT NULL,
    amount         NUMERIC(12,2) NOT NULL,
    duration_days  INT           NOT NULL,
    trial_days     INT           NOT NULL DEFAULT 0,
    active         BOOLEAN       NOT NULL DEFAULT TRUE,
    created_at     TIMESTAMPTZ   NOT NULL DEFAULT now()
);

CREATE TABLE driver_subscriptions (
    id               BIGSERIAL PRIMARY KEY,
    driver_user_id   BIGINT        NOT NULL REFERENCES users(id),
    plan_id          BIGINT REFERENCES subscription_plans(id),
    kind             VARCHAR(20)   NOT NULL, -- TRIAL, PAID, FREE_ACCESS, CUSTOM
    status           VARCHAR(20)   NOT NULL, -- PENDING_PAYMENT, ACTIVE, EXPIRED, CANCELLED
    start_at         TIMESTAMPTZ,
    end_at           TIMESTAMPTZ,
    amount           NUMERIC(12,2) NOT NULL DEFAULT 0,
    payment_id       BIGINT REFERENCES payments(id),
    granted_by       BIGINT,
    note             VARCHAR(300),
    expiry_notified  BOOLEAN       NOT NULL DEFAULT FALSE,
    created_at       TIMESTAMPTZ   NOT NULL DEFAULT now()
);
CREATE INDEX idx_driver_subs ON driver_subscriptions(driver_user_id, status);

-- Money owed to (+) or by (-) the driver. Settleable entries are paid out in settlements.
CREATE TABLE driver_ledger (
    id              BIGSERIAL PRIMARY KEY,
    driver_user_id  BIGINT        NOT NULL REFERENCES users(id),
    entry_type      VARCHAR(30)   NOT NULL, -- RIDE_EARNING, CASH_COLLECTED, COMMISSION, SUBSCRIPTION, BONUS, REFUND, ADJUSTMENT, CANCELLATION_COMPENSATION, DRIVER_CANCEL_PENALTY
    amount          NUMERIC(12,2) NOT NULL,
    payment_mode    VARCHAR(10)   NOT NULL DEFAULT 'NA', -- CASH, ONLINE, NA
    ride_type       VARCHAR(10),
    ride_id         BIGINT,
    reference       VARCHAR(60),
    note            VARCHAR(300),
    settleable      BOOLEAN       NOT NULL DEFAULT TRUE,
    settlement_id   BIGINT,
    created_by      BIGINT,
    created_at      TIMESTAMPTZ   NOT NULL DEFAULT now()
);
CREATE INDEX idx_ledger_driver ON driver_ledger(driver_user_id, created_at DESC);

CREATE TABLE bonus_plans (
    id            BIGSERIAL PRIMARY KEY,
    vehicle_type  VARCHAR(10)   NOT NULL,
    city_id       BIGINT REFERENCES cities(id),
    name          VARCHAR(100)  NOT NULL,
    ride_target   INT           NOT NULL,
    bonus_amount  NUMERIC(12,2) NOT NULL,
    min_rating    NUMERIC(3,2),
    valid_from    DATE          NOT NULL,
    valid_to      DATE          NOT NULL,
    active        BOOLEAN       NOT NULL DEFAULT TRUE,
    created_at    TIMESTAMPTZ   NOT NULL DEFAULT now()
);

CREATE TABLE driver_bonuses (
    id             BIGSERIAL PRIMARY KEY,
    plan_id        BIGINT        NOT NULL REFERENCES bonus_plans(id),
    driver_user_id BIGINT        NOT NULL REFERENCES users(id),
    rides_counted  INT           NOT NULL DEFAULT 0,
    status         VARCHAR(20)   NOT NULL, -- IN_PROGRESS, ELIGIBLE, APPROVED, PAID, REJECTED
    amount         NUMERIC(12,2) NOT NULL,
    approved_by    BIGINT,
    approved_at    TIMESTAMPTZ,
    paid_at        TIMESTAMPTZ,
    note           VARCHAR(300),
    updated_at     TIMESTAMPTZ   NOT NULL DEFAULT now(),
    UNIQUE (plan_id, driver_user_id)
);

CREATE TABLE settlements (
    id              BIGSERIAL PRIMARY KEY,
    driver_user_id  BIGINT        NOT NULL REFERENCES users(id),
    cycle           VARCHAR(10)   NOT NULL,
    period_end      TIMESTAMPTZ   NOT NULL,
    amount          NUMERIC(12,2) NOT NULL,
    entry_count     INT           NOT NULL,
    status          VARCHAR(20)   NOT NULL, -- PENDING, PROCESSING, COMPLETED, FAILED
    reference       VARCHAR(80),
    failure_reason  VARCHAR(300),
    processed_at    TIMESTAMPTZ,
    updated_by      BIGINT,
    created_at      TIMESTAMPTZ   NOT NULL DEFAULT now()
);
CREATE INDEX idx_settlements_driver ON settlements(driver_user_id, created_at DESC);

-- ---------------- FriendlyRide ----------------
CREATE TABLE fr_trips (
    id               BIGSERIAL PRIMARY KEY,
    driver_user_id   BIGINT        NOT NULL REFERENCES users(id),
    vehicle_id       BIGINT        NOT NULL REFERENCES vehicles(id),
    from_city_id     BIGINT        NOT NULL REFERENCES cities(id),
    to_city_id       BIGINT        NOT NULL REFERENCES cities(id),
    from_text        VARCHAR(200),
    to_text          VARCHAR(200),
    departure_at     TIMESTAMPTZ   NOT NULL,
    total_seats      INT           NOT NULL,
    available_seats  INT           NOT NULL,
    seat_price       NUMERIC(12,2) NOT NULL,
    distance_km      NUMERIC(8,1)  NOT NULL,
    status           VARCHAR(20)   NOT NULL, -- OPEN, FULL, STARTED, COMPLETED, CANCELLED
    notes            VARCHAR(500),
    cancel_reason    VARCHAR(300),
    created_at       TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_at       TIMESTAMPTZ   NOT NULL DEFAULT now(),
    version          INT           NOT NULL DEFAULT 0,
    CONSTRAINT chk_fr_seats CHECK (available_seats >= 0 AND available_seats <= total_seats)
);
CREATE INDEX idx_fr_trips_search ON fr_trips(from_city_id, to_city_id, departure_at);

CREATE TABLE fr_seat_requests (
    id                     BIGSERIAL PRIMARY KEY,
    trip_id                BIGINT        NOT NULL REFERENCES fr_trips(id),
    passenger_user_id      BIGINT        NOT NULL REFERENCES users(id),
    seats                  INT           NOT NULL,
    current_price_per_seat NUMERIC(12,2) NOT NULL,
    agreed_price_per_seat  NUMERIC(12,2),
    last_offer_by          VARCHAR(10)   NOT NULL, -- PASSENGER, DRIVER
    rounds                 INT           NOT NULL DEFAULT 1,
    status                 VARCHAR(20)   NOT NULL, -- PENDING, COUNTERED, ACCEPTED, REJECTED, CANCELLED, EXPIRED
    offer_expires_at       TIMESTAMPTZ   NOT NULL,
    created_at             TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_at             TIMESTAMPTZ   NOT NULL DEFAULT now(),
    version                INT           NOT NULL DEFAULT 0
);
CREATE INDEX idx_fr_requests_trip ON fr_seat_requests(trip_id);
CREATE INDEX idx_fr_requests_passenger ON fr_seat_requests(passenger_user_id);

CREATE TABLE fr_negotiations (
    id             BIGSERIAL PRIMARY KEY,
    request_id     BIGINT        NOT NULL REFERENCES fr_seat_requests(id),
    by_user_id     BIGINT,
    by_role        VARCHAR(10)   NOT NULL, -- PASSENGER, DRIVER, SYSTEM
    action         VARCHAR(10)   NOT NULL, -- OFFER, COUNTER, ACCEPT, REJECT, CANCEL, EXPIRE
    price_per_seat NUMERIC(12,2),
    created_at     TIMESTAMPTZ   NOT NULL DEFAULT now()
);
CREATE INDEX idx_fr_neg_request ON fr_negotiations(request_id, created_at);

-- ---------------- LocalRide ----------------
CREATE TABLE fare_configs (
    id                    BIGSERIAL PRIMARY KEY,
    city_id               BIGINT        NOT NULL REFERENCES cities(id),
    vehicle_type          VARCHAR(10)   NOT NULL, -- BIKE, AUTO, CAB
    base_fare             NUMERIC(12,2) NOT NULL,
    per_km                NUMERIC(12,2) NOT NULL,
    per_minute            NUMERIC(12,2) NOT NULL,
    minimum_fare          NUMERIC(12,2) NOT NULL,
    booking_fee           NUMERIC(12,2) NOT NULL DEFAULT 0,
    peak_multiplier       NUMERIC(4,2)  NOT NULL DEFAULT 1,
    peak_hours            VARCHAR(100),  -- e.g. 08:00-11:00,17:00-21:00 (India time)
    night_multiplier      NUMERIC(4,2)  NOT NULL DEFAULT 1,
    night_start           TIME,
    night_end             TIME,
    waiting_per_minute    NUMERIC(12,2) NOT NULL DEFAULT 0,
    free_waiting_minutes  INT           NOT NULL DEFAULT 3,
    discount_percent      NUMERIC(5,2)  NOT NULL DEFAULT 0,
    customer_cancel_fee   NUMERIC(12,2) NOT NULL DEFAULT 0,
    free_cancel_seconds   INT           NOT NULL DEFAULT 120,
    driver_cancel_penalty NUMERIC(12,2) NOT NULL DEFAULT 0,
    active                BOOLEAN       NOT NULL DEFAULT TRUE,
    updated_by            BIGINT,
    updated_at            TIMESTAMPTZ   NOT NULL DEFAULT now(),
    UNIQUE (city_id, vehicle_type)
);

CREATE TABLE local_rides (
    id                 BIGSERIAL PRIMARY KEY,
    ride_ref           VARCHAR(20)   NOT NULL UNIQUE,
    customer_user_id   BIGINT        NOT NULL REFERENCES users(id),
    driver_user_id     BIGINT REFERENCES users(id),
    vehicle_id         BIGINT REFERENCES vehicles(id),
    vehicle_type       VARCHAR(10)   NOT NULL,
    city_id            BIGINT        NOT NULL REFERENCES cities(id),
    pickup_lat         DOUBLE PRECISION NOT NULL,
    pickup_lng         DOUBLE PRECISION NOT NULL,
    pickup_address     VARCHAR(250),
    drop_lat           DOUBLE PRECISION NOT NULL,
    drop_lng           DOUBLE PRECISION NOT NULL,
    drop_address       VARCHAR(250),
    est_distance_km    NUMERIC(8,2)  NOT NULL,
    est_minutes        INT           NOT NULL,
    est_fare           NUMERIC(12,2) NOT NULL,
    final_distance_km  NUMERIC(8,2),
    final_minutes      INT,
    waiting_minutes    INT,
    final_fare         NUMERIC(12,2),
    previous_dues      NUMERIC(12,2) NOT NULL DEFAULT 0,
    fare_breakdown     VARCHAR(2000),
    payment_method     VARCHAR(20)   NOT NULL,
    payment_status     VARCHAR(20)   NOT NULL DEFAULT 'UNPAID', -- UNPAID, PAID, NOT_REQUIRED
    payment_id         BIGINT REFERENCES payments(id),
    status             VARCHAR(30)   NOT NULL, -- SEARCHING, ACCEPTED, ARRIVED, STARTED, COMPLETED, CANCELLED_BY_CUSTOMER, CANCELLED_BY_ADMIN, NO_DRIVER
    ride_otp           VARCHAR(6),
    match_attempts     INT           NOT NULL DEFAULT 0,
    requested_at       TIMESTAMPTZ   NOT NULL DEFAULT now(),
    accepted_at        TIMESTAMPTZ,
    arrived_at         TIMESTAMPTZ,
    started_at         TIMESTAMPTZ,
    completed_at       TIMESTAMPTZ,
    cancelled_at       TIMESTAMPTZ,
    cancelled_by       VARCHAR(10),
    cancel_reason      VARCHAR(300),
    cancellation_fee   NUMERIC(12,2) NOT NULL DEFAULT 0,
    fee_settled        BOOLEAN       NOT NULL DEFAULT FALSE,
    fee_driver_user_id BIGINT,
    version            INT           NOT NULL DEFAULT 0
);
CREATE INDEX idx_local_rides_customer ON local_rides(customer_user_id, requested_at DESC);
CREATE INDEX idx_local_rides_driver ON local_rides(driver_user_id, status);
CREATE INDEX idx_local_rides_status ON local_rides(status);

CREATE TABLE ride_offers (
    id              BIGSERIAL PRIMARY KEY,
    ride_id         BIGINT      NOT NULL REFERENCES local_rides(id),
    driver_user_id  BIGINT      NOT NULL REFERENCES users(id),
    distance_km     NUMERIC(8,2) NOT NULL,
    status          VARCHAR(20) NOT NULL, -- OFFERED, ACCEPTED, REJECTED, EXPIRED, CANCELLED
    offered_at      TIMESTAMPTZ NOT NULL DEFAULT now(),
    expires_at      TIMESTAMPTZ NOT NULL,
    responded_at    TIMESTAMPTZ
);
CREATE INDEX idx_ride_offers_ride ON ride_offers(ride_id);
CREATE INDEX idx_ride_offers_driver ON ride_offers(driver_user_id, status);

CREATE TABLE ride_location_points (
    id          BIGSERIAL PRIMARY KEY,
    ride_id     BIGINT           NOT NULL REFERENCES local_rides(id),
    lat         DOUBLE PRECISION NOT NULL,
    lng         DOUBLE PRECISION NOT NULL,
    recorded_at TIMESTAMPTZ      NOT NULL DEFAULT now()
);
CREATE INDEX idx_ride_points ON ride_location_points(ride_id, recorded_at);

-- ---------------- Shared ride things ----------------
CREATE TABLE ratings (
    id            BIGSERIAL PRIMARY KEY,
    ride_type     VARCHAR(10) NOT NULL, -- LOCAL, FRIENDLY
    ride_id       BIGINT      NOT NULL,
    from_user_id  BIGINT      NOT NULL REFERENCES users(id),
    to_user_id    BIGINT      NOT NULL REFERENCES users(id),
    rating        INT         NOT NULL CHECK (rating BETWEEN 1 AND 5),
    comment       VARCHAR(500),
    created_at    TIMESTAMPTZ NOT NULL DEFAULT now(),
    UNIQUE (ride_type, ride_id, from_user_id, to_user_id)
);
CREATE INDEX idx_ratings_to ON ratings(to_user_id);

CREATE TABLE trip_shares (
    id             BIGSERIAL PRIMARY KEY,
    token          VARCHAR(60) NOT NULL UNIQUE,
    user_id        BIGINT      NOT NULL REFERENCES users(id),
    ride_type      VARCHAR(10) NOT NULL,
    ride_id        BIGINT      NOT NULL,
    contact_name   VARCHAR(80),
    contact_phone  VARCHAR(15),
    expires_at     TIMESTAMPTZ NOT NULL,
    revoked_at     TIMESTAMPTZ,
    created_at     TIMESTAMPTZ NOT NULL DEFAULT now()
);

-- ---------------- Default settings (Admin can change them live) ----------------
INSERT INTO system_settings (setting_key, value, value_type, category, description) VALUES
('driver.location_fresh_seconds', '120', 'INT', 'LOCALRIDE', 'A driver location older than this is not used for matching'),
('driver.subscription.required_for_localride', 'true', 'BOOLEAN', 'SUBSCRIPTION', 'LocalRide drivers need an active subscription (trial, paid or free access) to go online'),
('driver.subscription.auto_trial', 'true', 'BOOLEAN', 'SUBSCRIPTION', 'Start the plan free trial automatically when a driver is approved'),
('driver.subscription.notify_days_before', '3', 'INT', 'SUBSCRIPTION', 'Send an expiry reminder this many days before the end'),
('driver.doc_expiry_alert_days', '30', 'INT', 'VERIFICATION', 'Warn drivers this many days before a document expires'),
('driver.auto_restrict_on_expiry', 'true', 'BOOLEAN', 'VERIFICATION', 'Block new rides when a required document has expired'),
('driver.vehicle.permit_required_types', 'AUTO,CAB', 'STRING', 'VERIFICATION', 'Vehicle types that need a PERMIT document'),
('driver.vehicle.fitness_required_types', 'CAB', 'STRING', 'VERIFICATION', 'Vehicle types that need a FITNESS document'),
('localride.match_radius_km', '5', 'DECIMAL', 'LOCALRIDE', 'Only drivers within this distance of the pickup get the request'),
('localride.offer_timeout_seconds', '30', 'INT', 'LOCALRIDE', 'A driver has this many seconds to accept before the next driver is tried'),
('localride.max_match_attempts', '5', 'INT', 'LOCALRIDE', 'After this many drivers, the ride becomes NO_DRIVER'),
('localride.commission_percent', '0', 'DECIMAL', 'LOCALRIDE', 'Platform commission on ride fares (0 = subscription model only)'),
('localride.share_link_hours', '6', 'INT', 'SAFETY', 'Trip share links stop working after this many hours'),
('friendlyride.platform_fee', '0', 'DECIMAL', 'FRIENDLYRIDE', 'FriendlyRide is FREE during launch. Must stay 0 until a separate business + legal decision'),
('friendlyride.max_price_per_km', '3.0', 'DECIMAL', 'FRIENDLYRIDE', 'Cost-sharing cap: seat price cannot be more than distance x this value'),
('friendlyride.offer_expiry_minutes', '30', 'INT', 'FRIENDLYRIDE', 'A price offer or counter-offer expires after this many minutes'),
('friendlyride.max_counter_rounds', '6', 'INT', 'FRIENDLYRIDE', 'Maximum offers + counter-offers on one seat request'),
('settlement.process_hour', '10', 'INT', 'SETTLEMENT', 'Hour of day (India time, 0-23) when settlements are created'),
('settlement.weekly_day', 'MONDAY', 'STRING', 'SETTLEMENT', 'Day of week for weekly settlements'),
('settlement.monthly_day', '1', 'INT', 'SETTLEMENT', 'Day of month for monthly settlements (1-28)');
