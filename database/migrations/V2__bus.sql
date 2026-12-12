-- RideBokking V2: BookTheBus (bus booking) tables.

CREATE TABLE bus_operators (
    id                BIGSERIAL PRIMARY KEY,
    name              VARCHAR(120) NOT NULL,
    legal_name        VARCHAR(160),
    contact_phone     VARCHAR(15)  NOT NULL,
    email             VARCHAR(150),
    gst_number        VARCHAR(20),
    status            VARCHAR(20)  NOT NULL DEFAULT 'PENDING', -- PENDING, APPROVED, REJECTED, SUSPENDED
    status_reason     VARCHAR(500),
    supports_transfer BOOLEAN      NOT NULL DEFAULT FALSE,     -- passenger transfer (needed for resale)
    rating_avg        NUMERIC(3,2) NOT NULL DEFAULT 0,
    rating_count      INT          NOT NULL DEFAULT 0,
    owner_user_id     BIGINT       NOT NULL REFERENCES users(id),
    created_at        TIMESTAMPTZ  NOT NULL DEFAULT now(),
    approved_at       TIMESTAMPTZ
);

CREATE TABLE operator_staff (
    id          BIGSERIAL PRIMARY KEY,
    operator_id BIGINT      NOT NULL REFERENCES bus_operators(id),
    user_id     BIGINT      NOT NULL REFERENCES users(id),
    staff_role  VARCHAR(20) NOT NULL, -- OWNER, MANAGER, BOOKING_STAFF, BOARDING_STAFF
    active      BOOLEAN     NOT NULL DEFAULT TRUE,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    UNIQUE (operator_id, user_id)
);

CREATE TABLE seat_layouts (
    id          BIGSERIAL PRIMARY KEY,
    operator_id BIGINT       NOT NULL REFERENCES bus_operators(id),
    name        VARCHAR(80)  NOT NULL,
    created_at  TIMESTAMPTZ  NOT NULL DEFAULT now()
);

CREATE TABLE layout_seats (
    id          BIGSERIAL PRIMARY KEY,
    layout_id   BIGINT      NOT NULL REFERENCES seat_layouts(id),
    seat_number VARCHAR(8)  NOT NULL,
    deck        VARCHAR(10) NOT NULL DEFAULT 'LOWER',  -- LOWER, UPPER
    row_no      INT         NOT NULL,
    col_no      INT         NOT NULL,
    seat_type   VARCHAR(15) NOT NULL,                  -- SEATER, SLEEPER, SEMI_SLEEPER
    position    VARCHAR(10) NOT NULL,                  -- WINDOW, AISLE, MIDDLE
    ladies_only BOOLEAN     NOT NULL DEFAULT FALSE,
    UNIQUE (layout_id, seat_number)
);

CREATE TABLE buses (
    id                  BIGSERIAL PRIMARY KEY,
    operator_id         BIGINT       NOT NULL REFERENCES bus_operators(id),
    registration_number VARCHAR(20)  NOT NULL UNIQUE,
    name                VARCHAR(100) NOT NULL,
    ac                  BOOLEAN      NOT NULL,
    seat_type           VARCHAR(15)  NOT NULL, -- main type shown in search
    layout_id           BIGINT       NOT NULL REFERENCES seat_layouts(id),
    amenities           VARCHAR(300) NOT NULL DEFAULT '',
    gps_enabled         BOOLEAN      NOT NULL DEFAULT FALSE,
    active              BOOLEAN      NOT NULL DEFAULT TRUE,
    created_at          TIMESTAMPTZ  NOT NULL DEFAULT now()
);

CREATE TABLE bus_routes (
    id               BIGSERIAL PRIMARY KEY,
    operator_id      BIGINT       NOT NULL REFERENCES bus_operators(id),
    from_city_id     BIGINT       NOT NULL REFERENCES cities(id),
    to_city_id       BIGINT       NOT NULL REFERENCES cities(id),
    distance_km      INT          NOT NULL,
    duration_minutes INT          NOT NULL,
    active           BOOLEAN      NOT NULL DEFAULT TRUE,
    created_at       TIMESTAMPTZ  NOT NULL DEFAULT now()
);

CREATE TABLE route_stops (
    id                 BIGSERIAL PRIMARY KEY,
    route_id           BIGINT       NOT NULL REFERENCES bus_routes(id),
    city_id            BIGINT       NOT NULL REFERENCES cities(id),
    name               VARCHAR(120) NOT NULL,
    address            VARCHAR(250),
    latitude           DOUBLE PRECISION,
    longitude          DOUBLE PRECISION,
    stop_type          VARCHAR(10)  NOT NULL, -- BOARDING, DROPPING
    minutes_from_start INT          NOT NULL DEFAULT 0
);
CREATE INDEX idx_route_stops_route ON route_stops(route_id);

CREATE TABLE bus_trips (
    id                  BIGSERIAL PRIMARY KEY,
    route_id            BIGINT        NOT NULL REFERENCES bus_routes(id),
    bus_id              BIGINT        NOT NULL REFERENCES buses(id),
    operator_id         BIGINT        NOT NULL REFERENCES bus_operators(id),
    from_city_id        BIGINT        NOT NULL REFERENCES cities(id),
    to_city_id          BIGINT        NOT NULL REFERENCES cities(id),
    departure_at        TIMESTAMPTZ   NOT NULL,
    arrival_at          TIMESTAMPTZ   NOT NULL,
    base_fare           NUMERIC(12,2) NOT NULL,
    status              VARCHAR(15)   NOT NULL DEFAULT 'SCHEDULED', -- SCHEDULED, BOARDING, DEPARTED, ARRIVED, DELAYED, CANCELLED
    delay_minutes       INT           NOT NULL DEFAULT 0,
    status_message      VARCHAR(300),
    current_lat         DOUBLE PRECISION,
    current_lng         DOUBLE PRECISION,
    location_updated_at TIMESTAMPTZ,
    reminder_sent       BOOLEAN       NOT NULL DEFAULT FALSE,
    cancel_reason       VARCHAR(300),
    created_at          TIMESTAMPTZ   NOT NULL DEFAULT now(),
    version             INT           NOT NULL DEFAULT 0
);
CREATE INDEX idx_trips_search ON bus_trips(from_city_id, to_city_id, departure_at);
CREATE INDEX idx_trips_operator ON bus_trips(operator_id, departure_at);

CREATE TABLE trip_seats (
    id                BIGSERIAL PRIMARY KEY,
    trip_id           BIGINT        NOT NULL REFERENCES bus_trips(id),
    seat_number       VARCHAR(8)    NOT NULL,
    deck              VARCHAR(10)   NOT NULL,
    row_no            INT           NOT NULL,
    col_no            INT           NOT NULL,
    seat_type         VARCHAR(15)   NOT NULL,
    position          VARCHAR(10)   NOT NULL,
    ladies_only       BOOLEAN       NOT NULL DEFAULT FALSE,
    status            VARCHAR(10)   NOT NULL DEFAULT 'AVAILABLE', -- AVAILABLE, LOCKED, BOOKED, BLOCKED
    locked_by_user_id BIGINT,
    lock_expires_at   TIMESTAMPTZ,
    locked_fare       NUMERIC(12,2),  -- price frozen when the seat was locked
    booking_id        BIGINT,
    version           INT           NOT NULL DEFAULT 0,
    UNIQUE (trip_id, seat_number)
);
CREATE INDEX idx_trip_seats_lock ON trip_seats(status, lock_expires_at);

CREATE TABLE pricing_rules (
    id                 BIGSERIAL PRIMARY KEY,
    name               VARCHAR(100)  NOT NULL,
    rule_type          VARCHAR(20)   NOT NULL, -- WEEKEND, FESTIVAL, PEAK_SEASON, EARLY_BIRD, LAST_MINUTE, ROUTE, SEAT_CATEGORY
    operator_id        BIGINT REFERENCES bus_operators(id), -- null = platform rule (Admin)
    route_id           BIGINT REFERENCES bus_routes(id),
    seat_type          VARCHAR(15),
    multiplier         NUMERIC(5,2)  NOT NULL,
    start_date         DATE,
    end_date           DATE,
    min_days_before    INT,
    max_hours_before   INT,
    active             BOOLEAN       NOT NULL DEFAULT TRUE,
    created_by         BIGINT,
    created_at         TIMESTAMPTZ   NOT NULL DEFAULT now()
);

CREATE TABLE bus_offers (
    id                   BIGSERIAL PRIMARY KEY,
    code                 VARCHAR(30)   NOT NULL UNIQUE,
    title                VARCHAR(120)  NOT NULL,
    description          VARCHAR(500),
    offer_type           VARCHAR(20)   NOT NULL, -- FIRST_BOOKING, FESTIVAL, ROUTE, OPERATOR, FAMILY, GROUP, PROMO
    discount_type        VARCHAR(10)   NOT NULL, -- PERCENT, FLAT
    discount_value       NUMERIC(12,2) NOT NULL,
    max_discount         NUMERIC(12,2),
    min_amount           NUMERIC(12,2) NOT NULL DEFAULT 0,
    min_passengers       INT           NOT NULL DEFAULT 1,
    route_id             BIGINT REFERENCES bus_routes(id),
    operator_id          BIGINT REFERENCES bus_operators(id),
    valid_from           TIMESTAMPTZ   NOT NULL,
    valid_to             TIMESTAMPTZ   NOT NULL,
    usage_limit_total    INT,
    usage_limit_per_user INT           NOT NULL DEFAULT 1,
    used_count           INT           NOT NULL DEFAULT 0,
    cashback             BOOLEAN       NOT NULL DEFAULT FALSE, -- true: value is given as loyalty points after travel booking instead of price cut
    active               BOOLEAN       NOT NULL DEFAULT TRUE,
    created_at           TIMESTAMPTZ   NOT NULL DEFAULT now(),
    version              INT           NOT NULL DEFAULT 0
);

CREATE TABLE offer_usages (
    id         BIGSERIAL PRIMARY KEY,
    offer_id   BIGINT        NOT NULL REFERENCES bus_offers(id),
    user_id    BIGINT        NOT NULL REFERENCES users(id),
    booking_id BIGINT        NOT NULL,
    amount     NUMERIC(12,2) NOT NULL,
    created_at TIMESTAMPTZ   NOT NULL DEFAULT now()
);

CREATE TABLE cancellation_rules (
    id               BIGSERIAL PRIMARY KEY,
    operator_id      BIGINT REFERENCES bus_operators(id), -- null = platform default
    hours_before_min INT     NOT NULL,  -- rule applies when hours left >= this value
    refund_percent   INT     NOT NULL,
    active           BOOLEAN NOT NULL DEFAULT TRUE
);

CREATE TABLE corporate_accounts (
    id               BIGSERIAL PRIMARY KEY,
    name             VARCHAR(150) NOT NULL,
    gst_number       VARCHAR(20),
    billing_email    VARCHAR(150),
    discount_percent NUMERIC(5,2) NOT NULL DEFAULT 0,
    active           BOOLEAN      NOT NULL DEFAULT TRUE,
    created_at       TIMESTAMPTZ  NOT NULL DEFAULT now()
);

CREATE TABLE corporate_members (
    id          BIGSERIAL PRIMARY KEY,
    account_id  BIGINT      NOT NULL REFERENCES corporate_accounts(id),
    user_id     BIGINT      NOT NULL REFERENCES users(id),
    member_role VARCHAR(15) NOT NULL DEFAULT 'EMPLOYEE', -- ADMIN, EMPLOYEE
    active      BOOLEAN     NOT NULL DEFAULT TRUE,
    UNIQUE (account_id, user_id)
);

CREATE TABLE bus_bookings (
    id                   BIGSERIAL PRIMARY KEY,
    booking_ref          VARCHAR(20)   NOT NULL UNIQUE,
    user_id              BIGINT        NOT NULL REFERENCES users(id),
    trip_id              BIGINT        NOT NULL REFERENCES bus_trips(id),
    status               VARCHAR(25)   NOT NULL, -- PENDING_PAYMENT, CONFIRMED, PARTIALLY_CANCELLED, CANCELLED, EXPIRED, FAILED
    source               VARCHAR(15)   NOT NULL DEFAULT 'DIRECT', -- DIRECT, RESALE, WAITLIST
    boarding_stop_id     BIGINT REFERENCES route_stops(id),
    dropping_stop_id     BIGINT REFERENCES route_stops(id),
    base_amount          NUMERIC(12,2) NOT NULL,
    offer_id             BIGINT REFERENCES bus_offers(id),
    offer_code           VARCHAR(30),
    offer_discount       NUMERIC(12,2) NOT NULL DEFAULT 0,
    cashback_points      INT           NOT NULL DEFAULT 0,
    corporate_account_id BIGINT REFERENCES corporate_accounts(id),
    corporate_discount   NUMERIC(12,2) NOT NULL DEFAULT 0,
    birthday_discount    NUMERIC(12,2) NOT NULL DEFAULT 0,
    loyalty_points_used  INT           NOT NULL DEFAULT 0,
    loyalty_discount     NUMERIC(12,2) NOT NULL DEFAULT 0,
    total_amount         NUMERIC(12,2) NOT NULL,
    refunded_amount      NUMERIC(12,2) NOT NULL DEFAULT 0,
    contact_phone        VARCHAR(15),
    contact_email        VARCHAR(150),
    payment_id           BIGINT,
    created_at           TIMESTAMPTZ   NOT NULL DEFAULT now(),
    expires_at           TIMESTAMPTZ,
    confirmed_at         TIMESTAMPTZ,
    cancelled_at         TIMESTAMPTZ,
    version              INT           NOT NULL DEFAULT 0
);
CREATE INDEX idx_bookings_user ON bus_bookings(user_id, created_at DESC);
CREATE INDEX idx_bookings_trip ON bus_bookings(trip_id);

CREATE TABLE booking_passengers (
    id               BIGSERIAL PRIMARY KEY,
    booking_id       BIGINT        NOT NULL REFERENCES bus_bookings(id),
    trip_id          BIGINT        NOT NULL REFERENCES bus_trips(id),
    trip_seat_id     BIGINT        NOT NULL REFERENCES trip_seats(id),
    seat_number      VARCHAR(8)    NOT NULL,
    holder_user_id   BIGINT        NOT NULL REFERENCES users(id), -- who owns this ticket now
    name             VARCHAR(120)  NOT NULL,
    age              INT           NOT NULL,
    gender           VARCHAR(10)   NOT NULL,
    assistance       VARCHAR(15)   NOT NULL DEFAULT 'NONE', -- NONE, SENIOR, DISABILITY, WHEELCHAIR
    lower_berth_pref BOOLEAN       NOT NULL DEFAULT FALSE,
    fare             NUMERIC(12,2) NOT NULL,  -- seat price (frozen)
    paid_amount      NUMERIC(12,2) NOT NULL DEFAULT 0, -- share of the money actually paid
    status           VARCHAR(15)   NOT NULL,  -- PENDING, CONFIRMED, CANCELLED, TRANSFERRED, EXPIRED
    ticket_no        VARCHAR(20)   UNIQUE,
    qr_token         VARCHAR(60)   UNIQUE,
    qr_valid         BOOLEAN       NOT NULL DEFAULT FALSE,
    boarded_at       TIMESTAMPTZ,
    boarded_by       BIGINT,
    refund_amount    NUMERIC(12,2) NOT NULL DEFAULT 0,
    cancelled_at     TIMESTAMPTZ,
    created_at       TIMESTAMPTZ   NOT NULL DEFAULT now(),
    version          INT           NOT NULL DEFAULT 0
);
CREATE INDEX idx_passengers_booking ON booking_passengers(booking_id);
CREATE INDEX idx_passengers_trip ON booking_passengers(trip_id);

CREATE TABLE boarding_scans (
    id           BIGSERIAL PRIMARY KEY,
    passenger_id BIGINT,
    trip_id      BIGINT,
    scanned_by   BIGINT      NOT NULL,
    result       VARCHAR(20) NOT NULL, -- BOARDED, DUPLICATE, INVALID, WRONG_TRIP
    created_at   TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE saved_passengers (
    id         BIGSERIAL PRIMARY KEY,
    user_id    BIGINT       NOT NULL REFERENCES users(id),
    name       VARCHAR(120) NOT NULL,
    age        INT          NOT NULL,
    gender     VARCHAR(10)  NOT NULL,
    assistance VARCHAR(15)  NOT NULL DEFAULT 'NONE',
    created_at TIMESTAMPTZ  NOT NULL DEFAULT now()
);

CREATE TABLE bus_search_history (
    id           BIGSERIAL PRIMARY KEY,
    user_id      BIGINT      NOT NULL REFERENCES users(id),
    from_city_id BIGINT      NOT NULL,
    to_city_id   BIGINT      NOT NULL,
    journey_date DATE        NOT NULL,
    created_at   TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX idx_search_history_user ON bus_search_history(user_id, created_at DESC);

CREATE TABLE resale_listings (
    id                 BIGSERIAL PRIMARY KEY,
    passenger_id       BIGINT        NOT NULL REFERENCES booking_passengers(id),
    booking_id         BIGINT        NOT NULL REFERENCES bus_bookings(id),
    trip_id            BIGINT        NOT NULL REFERENCES bus_trips(id),
    seller_user_id     BIGINT        NOT NULL REFERENCES users(id),
    original_fare      NUMERIC(12,2) NOT NULL,
    asking_price       NUMERIC(12,2) NOT NULL,
    platform_fee       NUMERIC(12,2) NOT NULL,
    seller_payout      NUMERIC(12,2) NOT NULL,
    gender_restriction VARCHAR(10)   NOT NULL,
    status             VARCHAR(12)   NOT NULL, -- ACTIVE, LOCKED, SOLD, CANCELLED, EXPIRED
    buyer_user_id      BIGINT REFERENCES users(id),
    buyer_name         VARCHAR(120),
    buyer_age          INT,
    locked_until       TIMESTAMPTZ,
    payment_id         BIGINT,
    new_passenger_id   BIGINT,
    payout_status      VARCHAR(12)   NOT NULL DEFAULT 'NONE', -- NONE, RELEASED, PAID
    created_at         TIMESTAMPTZ   NOT NULL DEFAULT now(),
    sold_at            TIMESTAMPTZ,
    version            INT           NOT NULL DEFAULT 0
);
-- A ticket can have only one open listing at a time.
CREATE UNIQUE INDEX uq_resale_open ON resale_listings(passenger_id) WHERE status IN ('ACTIVE', 'LOCKED');

CREATE TABLE waitlist_entries (
    id               BIGSERIAL PRIMARY KEY,
    trip_id          BIGINT      NOT NULL REFERENCES bus_trips(id),
    user_id          BIGINT      NOT NULL REFERENCES users(id),
    seats_requested  INT         NOT NULL,
    priority         INT         NOT NULL DEFAULT 0, -- higher first, then oldest first
    status           VARCHAR(12) NOT NULL, -- WAITING, OFFERED, ACCEPTED, EXPIRED, CANCELLED
    offered_seats    VARCHAR(100),
    offered_at       TIMESTAMPTZ,
    offer_expires_at TIMESTAMPTZ,
    booking_id       BIGINT,
    created_at       TIMESTAMPTZ NOT NULL DEFAULT now(),
    version          INT         NOT NULL DEFAULT 0
);
CREATE INDEX idx_waitlist_trip ON waitlist_entries(trip_id, status);

CREATE TABLE loyalty_accounts (
    user_id        BIGINT PRIMARY KEY REFERENCES users(id),
    points_balance INT         NOT NULL DEFAULT 0,
    updated_at     TIMESTAMPTZ NOT NULL DEFAULT now(),
    version        INT         NOT NULL DEFAULT 0
);

CREATE TABLE loyalty_transactions (
    id         BIGSERIAL PRIMARY KEY,
    user_id    BIGINT       NOT NULL REFERENCES users(id),
    points     INT          NOT NULL, -- + earn, - redeem/expire
    txn_type   VARCHAR(15)  NOT NULL, -- EARN, REDEEM, EXPIRE, REFERRAL, FESTIVAL, CASHBACK, REVERSAL
    reference  VARCHAR(60),
    remaining  INT          NOT NULL DEFAULT 0, -- for earn rows: points not yet used/expired
    expires_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE INDEX idx_loyalty_user ON loyalty_transactions(user_id, created_at DESC);

CREATE TABLE insurance_partners (
    id             BIGSERIAL PRIMARY KEY,
    name           VARCHAR(120) NOT NULL,
    licence_number VARCHAR(60),
    api_configured BOOLEAN      NOT NULL DEFAULT FALSE,
    active         BOOLEAN      NOT NULL DEFAULT FALSE,
    created_at     TIMESTAMPTZ  NOT NULL DEFAULT now()
);

CREATE TABLE bus_ratings (
    id          BIGSERIAL PRIMARY KEY,
    booking_id  BIGINT       NOT NULL UNIQUE REFERENCES bus_bookings(id),
    user_id     BIGINT       NOT NULL REFERENCES users(id),
    operator_id BIGINT       NOT NULL REFERENCES bus_operators(id),
    trip_id     BIGINT       NOT NULL REFERENCES bus_trips(id),
    rating      INT          NOT NULL CHECK (rating BETWEEN 1 AND 5),
    comment     VARCHAR(500),
    created_at  TIMESTAMPTZ  NOT NULL DEFAULT now()
);

CREATE TABLE operator_settlements (
    id                BIGSERIAL PRIMARY KEY,
    operator_id       BIGINT        NOT NULL REFERENCES bus_operators(id),
    period_start      DATE          NOT NULL,
    period_end        DATE          NOT NULL,
    gross_amount      NUMERIC(12,2) NOT NULL,
    commission_amount NUMERIC(12,2) NOT NULL,
    refund_amount     NUMERIC(12,2) NOT NULL,
    net_amount        NUMERIC(12,2) NOT NULL,
    status            VARCHAR(12)   NOT NULL, -- PENDING, PROCESSING, COMPLETED, FAILED
    note              VARCHAR(300),
    created_at        TIMESTAMPTZ   NOT NULL DEFAULT now(),
    processed_at      TIMESTAMPTZ,
    UNIQUE (operator_id, period_start, period_end)
);
