-- RideBokking V1: core tables shared by all modules.
-- Simple rule: money is numeric(12,2) in Indian Rupees; time is timestamptz (stored in UTC).

CREATE TABLE users (
    id               BIGSERIAL PRIMARY KEY,
    phone            VARCHAR(15)  NOT NULL UNIQUE,
    email            VARCHAR(150) UNIQUE,
    full_name        VARCHAR(120) NOT NULL,
    gender           VARCHAR(10),               -- MALE, FEMALE, OTHER
    date_of_birth    DATE,
    password_hash    VARCHAR(100) NOT NULL,
    status           VARCHAR(20)  NOT NULL DEFAULT 'ACTIVE', -- ACTIVE, SUSPENDED, DELETED
    suspension_reason VARCHAR(500),
    phone_verified   BOOLEAN      NOT NULL DEFAULT FALSE,
    preferred_language VARCHAR(10) NOT NULL DEFAULT 'en',
    theme_mode       VARCHAR(10)  NOT NULL DEFAULT 'SYSTEM', -- LIGHT, DARK, SYSTEM
    accent_color     VARCHAR(20),
    referral_code    VARCHAR(12)  UNIQUE,
    referred_by      BIGINT REFERENCES users(id),
    test_account     BOOLEAN      NOT NULL DEFAULT FALSE,
    created_at       TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at       TIMESTAMPTZ  NOT NULL DEFAULT now(),
    deleted_at       TIMESTAMPTZ
);

CREATE TABLE user_roles (
    user_id BIGINT      NOT NULL REFERENCES users(id),
    role    VARCHAR(30) NOT NULL, -- CUSTOMER, DRIVER, OPERATOR, SUPER_ADMIN, CITY_ADMIN, SUPPORT_ADMIN
    PRIMARY KEY (user_id, role)
);

CREATE TABLE otp_codes (
    id          BIGSERIAL PRIMARY KEY,
    phone       VARCHAR(15) NOT NULL,
    purpose     VARCHAR(20) NOT NULL, -- REGISTER, LOGIN, RESET_PASSWORD
    code_hash   VARCHAR(100) NOT NULL,
    attempts    INT         NOT NULL DEFAULT 0,
    expires_at  TIMESTAMPTZ NOT NULL,
    consumed_at TIMESTAMPTZ,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX idx_otp_phone ON otp_codes(phone, purpose, created_at DESC);

CREATE TABLE user_sessions (
    id                 UUID PRIMARY KEY,
    user_id            BIGINT       NOT NULL REFERENCES users(id),
    refresh_token_hash VARCHAR(100) NOT NULL,
    device_id          VARCHAR(100),
    device_name        VARCHAR(120),
    platform           VARCHAR(20),
    ip_address         VARCHAR(60),
    push_token         VARCHAR(300),
    created_at         TIMESTAMPTZ  NOT NULL DEFAULT now(),
    last_seen_at       TIMESTAMPTZ  NOT NULL DEFAULT now(),
    expires_at         TIMESTAMPTZ  NOT NULL,
    revoked_at         TIMESTAMPTZ
);
CREATE INDEX idx_sessions_user ON user_sessions(user_id);

CREATE TABLE audit_logs (
    id            BIGSERIAL PRIMARY KEY,
    actor_user_id BIGINT,
    action        VARCHAR(80)  NOT NULL,
    entity_type   VARCHAR(60)  NOT NULL,
    entity_id     VARCHAR(60),
    old_value     TEXT,
    new_value     TEXT,
    reason        VARCHAR(500),
    ip_address    VARCHAR(60),
    created_at    TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE INDEX idx_audit_entity ON audit_logs(entity_type, entity_id);
CREATE INDEX idx_audit_created ON audit_logs(created_at DESC);

-- Admin-configurable business settings (no app rebuild needed to change them).
CREATE TABLE system_settings (
    setting_key  VARCHAR(100) PRIMARY KEY,
    value        VARCHAR(2000) NOT NULL,
    value_type   VARCHAR(20)  NOT NULL DEFAULT 'STRING', -- STRING, INT, DECIMAL, BOOLEAN, JSON
    category     VARCHAR(40)  NOT NULL DEFAULT 'GENERAL',
    description  VARCHAR(500),
    updated_by   BIGINT,
    updated_at   TIMESTAMPTZ  NOT NULL DEFAULT now()
);

CREATE TABLE cities (
    id               BIGSERIAL PRIMARY KEY,
    name             VARCHAR(80) NOT NULL,
    state            VARCHAR(80) NOT NULL,
    code             VARCHAR(10) NOT NULL UNIQUE,
    latitude         NUMERIC(9,6) NOT NULL,
    longitude        NUMERIC(9,6) NOT NULL,
    default_language VARCHAR(10) NOT NULL DEFAULT 'en',
    popular          BOOLEAN     NOT NULL DEFAULT FALSE,
    active           BOOLEAN     NOT NULL DEFAULT TRUE,
    bus_enabled      BOOLEAN     NOT NULL DEFAULT TRUE,
    friendly_ride_enabled BOOLEAN NOT NULL DEFAULT TRUE,
    local_ride_enabled BOOLEAN   NOT NULL DEFAULT FALSE,
    created_at       TIMESTAMPTZ NOT NULL DEFAULT now()
);

-- Circle-shaped LocalRide service area: a point is inside if its distance to the centre <= radius.
CREATE TABLE service_areas (
    id         BIGSERIAL PRIMARY KEY,
    city_id    BIGINT       NOT NULL REFERENCES cities(id),
    name       VARCHAR(100) NOT NULL,
    center_lat NUMERIC(9,6) NOT NULL,
    center_lng NUMERIC(9,6) NOT NULL,
    radius_km  NUMERIC(7,2) NOT NULL,
    active     BOOLEAN      NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ  NOT NULL DEFAULT now()
);

-- City Admin can only see data of the cities listed here.
CREATE TABLE admin_city_scopes (
    user_id BIGINT NOT NULL REFERENCES users(id),
    city_id BIGINT NOT NULL REFERENCES cities(id),
    PRIMARY KEY (user_id, city_id)
);

CREATE TABLE payments (
    id                  BIGSERIAL PRIMARY KEY,
    payment_ref         VARCHAR(30)  NOT NULL UNIQUE,
    user_id             BIGINT       NOT NULL REFERENCES users(id),
    purpose             VARCHAR(30)  NOT NULL, -- BUS_BOOKING, RESALE_PURCHASE, WAITLIST_BOOKING, DRIVER_SUBSCRIPTION, LOCAL_RIDE
    reference_id        BIGINT       NOT NULL,
    amount              NUMERIC(12,2) NOT NULL,
    currency            VARCHAR(3)   NOT NULL DEFAULT 'INR',
    method              VARCHAR(20)  NOT NULL, -- UPI, DEBIT_CARD, CREDIT_CARD, NET_BANKING, CASH, WALLET
    provider            VARCHAR(30)  NOT NULL,
    provider_order_id   VARCHAR(80),
    provider_payment_id VARCHAR(80),
    status              VARCHAR(25)  NOT NULL, -- CREATED, SUCCESS, FAILED, REFUNDED, PARTIALLY_REFUNDED, CANCELLED
    idempotency_key     VARCHAR(80)  NOT NULL UNIQUE,
    refunded_amount     NUMERIC(12,2) NOT NULL DEFAULT 0,
    failure_reason      VARCHAR(300),
    created_at          TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at          TIMESTAMPTZ  NOT NULL DEFAULT now(),
    version             INT          NOT NULL DEFAULT 0
);
CREATE INDEX idx_payments_ref ON payments(purpose, reference_id);
CREATE INDEX idx_payments_user ON payments(user_id, created_at DESC);

CREATE TABLE refunds (
    id                 BIGSERIAL PRIMARY KEY,
    refund_ref         VARCHAR(30)  NOT NULL UNIQUE,
    payment_id         BIGINT       NOT NULL REFERENCES payments(id),
    amount             NUMERIC(12,2) NOT NULL,
    reason             VARCHAR(300) NOT NULL,
    status             VARCHAR(20)  NOT NULL, -- PENDING, PROCESSING, COMPLETED, FAILED
    provider_refund_id VARCHAR(80),
    initiated_by       BIGINT,
    created_at         TIMESTAMPTZ  NOT NULL DEFAULT now(),
    processed_at       TIMESTAMPTZ
);
CREATE INDEX idx_refunds_payment ON refunds(payment_id);

CREATE TABLE languages (
    code        VARCHAR(10) PRIMARY KEY,
    name        VARCHAR(60) NOT NULL,
    native_name VARCHAR(60) NOT NULL,
    enabled     BOOLEAN     NOT NULL DEFAULT FALSE,
    is_default  BOOLEAN     NOT NULL DEFAULT FALSE,
    sort_order  INT         NOT NULL DEFAULT 100
);

CREATE TABLE translations (
    id            BIGSERIAL PRIMARY KEY,
    language_code VARCHAR(10)  NOT NULL REFERENCES languages(code),
    msg_key       VARCHAR(150) NOT NULL,
    value         TEXT         NOT NULL,
    published     BOOLEAN      NOT NULL DEFAULT FALSE,
    updated_by    BIGINT,
    updated_at    TIMESTAMPTZ  NOT NULL DEFAULT now(),
    UNIQUE (language_code, msg_key)
);

CREATE TABLE notification_templates (
    id            BIGSERIAL PRIMARY KEY,
    code          VARCHAR(60)  NOT NULL,  -- e.g. BOOKING_CONFIRMED
    channel       VARCHAR(10)  NOT NULL,  -- PUSH, SMS, EMAIL, IN_APP
    language_code VARCHAR(10)  NOT NULL,
    title         VARCHAR(200) NOT NULL,
    body          VARCHAR(2000) NOT NULL, -- placeholders like {bookingRef}
    active        BOOLEAN      NOT NULL DEFAULT TRUE,
    UNIQUE (code, channel, language_code)
);

CREATE TABLE notifications (
    id             BIGSERIAL PRIMARY KEY,
    user_id        BIGINT       NOT NULL REFERENCES users(id),
    code           VARCHAR(60)  NOT NULL,
    channel        VARCHAR(10)  NOT NULL,
    title          VARCHAR(200) NOT NULL,
    body           VARCHAR(2000) NOT NULL,
    status         VARCHAR(10)  NOT NULL, -- QUEUED, SENT, FAILED, READ
    provider       VARCHAR(30),
    failure_reason VARCHAR(300),
    created_at     TIMESTAMPTZ  NOT NULL DEFAULT now(),
    sent_at        TIMESTAMPTZ,
    read_at        TIMESTAMPTZ
);
CREATE INDEX idx_notifications_user ON notifications(user_id, created_at DESC);
