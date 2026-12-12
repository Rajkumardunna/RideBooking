-- RideBokking V4: support tickets, safety (SOS, trusted contacts, block, report), chatbot, translation drafts.

CREATE TABLE support_tickets (
    id             BIGSERIAL PRIMARY KEY,
    ticket_ref     VARCHAR(20)   NOT NULL UNIQUE,
    user_id        BIGINT        NOT NULL REFERENCES users(id),
    requester_role VARCHAR(20)   NOT NULL,            -- CUSTOMER, DRIVER, OPERATOR
    category       VARCHAR(20)   NOT NULL,            -- BOOKING, PAYMENT, CANCELLATION, REFUND, TICKET, SUBSCRIPTION, EARNINGS, DOCUMENTS, RIDE, OTHER
    subject        VARCHAR(150)  NOT NULL,
    description    VARCHAR(4000) NOT NULL,
    status         VARCHAR(20)   NOT NULL DEFAULT 'OPEN', -- OPEN, IN_PROGRESS, RESOLVED, CLOSED
    priority       VARCHAR(10)   NOT NULL DEFAULT 'NORMAL', -- LOW, NORMAL, HIGH, URGENT
    related_type   VARCHAR(30),
    related_id     BIGINT,
    assigned_to    BIGINT REFERENCES users(id),
    created_at     TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_at     TIMESTAMPTZ   NOT NULL DEFAULT now(),
    resolved_at    TIMESTAMPTZ
);
CREATE INDEX idx_tickets_user ON support_tickets(user_id, created_at DESC);
CREATE INDEX idx_tickets_status ON support_tickets(status, created_at DESC);

CREATE TABLE ticket_messages (
    id             BIGSERIAL PRIMARY KEY,
    ticket_id      BIGINT        NOT NULL REFERENCES support_tickets(id),
    sender_user_id BIGINT        NOT NULL REFERENCES users(id),
    from_staff     BOOLEAN       NOT NULL DEFAULT FALSE,
    message        VARCHAR(4000) NOT NULL,
    created_at     TIMESTAMPTZ   NOT NULL DEFAULT now()
);
CREATE INDEX idx_ticket_messages ON ticket_messages(ticket_id, created_at);

CREATE TABLE trusted_contacts (
    id         BIGSERIAL PRIMARY KEY,
    user_id    BIGINT      NOT NULL REFERENCES users(id),
    name       VARCHAR(80) NOT NULL,
    phone      VARCHAR(15) NOT NULL,
    relation   VARCHAR(40),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    UNIQUE (user_id, phone)
);

-- SOS: the platform records and alerts. It is NOT an emergency service (users are told to call 112).
CREATE TABLE sos_incidents (
    id               BIGSERIAL PRIMARY KEY,
    incident_ref     VARCHAR(20)  NOT NULL UNIQUE,
    user_id          BIGINT       NOT NULL REFERENCES users(id),
    ride_type        VARCHAR(20),               -- BUS, FRIENDLY_RIDE, LOCAL_RIDE
    ride_id          BIGINT,
    latitude         NUMERIC(9,6) NOT NULL,
    longitude        NUMERIC(9,6) NOT NULL,
    message          VARCHAR(500),
    status           VARCHAR(20)  NOT NULL DEFAULT 'OPEN', -- OPEN, ACKNOWLEDGED, RESOLVED
    last_location_at TIMESTAMPTZ  NOT NULL DEFAULT now(),
    acknowledged_by  BIGINT REFERENCES users(id),
    acknowledged_at  TIMESTAMPTZ,
    resolved_by      BIGINT REFERENCES users(id),
    resolved_at      TIMESTAMPTZ,
    resolution_note  VARCHAR(1000),
    created_at       TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE INDEX idx_sos_status ON sos_incidents(status, created_at DESC);

-- One row per trusted contact alerted for an SOS (contacts are not app users).
CREATE TABLE sos_contact_alerts (
    id             BIGSERIAL PRIMARY KEY,
    incident_id    BIGINT       NOT NULL REFERENCES sos_incidents(id),
    contact_name   VARCHAR(80)  NOT NULL,
    contact_phone  VARCHAR(15)  NOT NULL,
    channel        VARCHAR(10)  NOT NULL,
    provider       VARCHAR(30),
    status         VARCHAR(10)  NOT NULL, -- SENT, FAILED
    failure_reason VARCHAR(300),
    created_at     TIMESTAMPTZ  NOT NULL DEFAULT now()
);

CREATE TABLE user_blocks (
    id         BIGSERIAL PRIMARY KEY,
    blocker_id BIGINT       NOT NULL REFERENCES users(id),
    blocked_id BIGINT       NOT NULL REFERENCES users(id),
    reason     VARCHAR(300),
    created_at TIMESTAMPTZ  NOT NULL DEFAULT now(),
    UNIQUE (blocker_id, blocked_id)
);

CREATE TABLE user_reports (
    id          BIGSERIAL PRIMARY KEY,
    reporter_id BIGINT        NOT NULL REFERENCES users(id),
    reported_id BIGINT        NOT NULL REFERENCES users(id),
    ride_type   VARCHAR(20),
    ride_id     BIGINT,
    reason      VARCHAR(40)   NOT NULL, -- UNSAFE_DRIVING, RUDE_BEHAVIOUR, HARASSMENT, FRAUD, NO_SHOW, OTHER
    details     VARCHAR(2000),
    status      VARCHAR(20)   NOT NULL DEFAULT 'OPEN', -- OPEN, REVIEWED, ACTION_TAKEN, DISMISSED
    reviewed_by BIGINT REFERENCES users(id),
    review_note VARCHAR(1000),
    reviewed_at TIMESTAMPTZ,
    created_at  TIMESTAMPTZ   NOT NULL DEFAULT now()
);
CREATE INDEX idx_reports_status ON user_reports(status, created_at DESC);

-- Rule-based chatbot. Keywords are comma separated; best keyword match wins.
CREATE TABLE chatbot_intents (
    id            BIGSERIAL PRIMARY KEY,
    role          VARCHAR(20)   NOT NULL, -- CUSTOMER, DRIVER, ADMIN
    topic         VARCHAR(40)   NOT NULL,
    language_code VARCHAR(10)   NOT NULL REFERENCES languages(code),
    keywords      VARCHAR(1000) NOT NULL,
    answer        VARCHAR(4000) NOT NULL,
    active        BOOLEAN       NOT NULL DEFAULT TRUE,
    sort_order    INT           NOT NULL DEFAULT 100,
    updated_by    BIGINT,
    updated_at    TIMESTAMPTZ   NOT NULL DEFAULT now(),
    UNIQUE (role, topic, language_code)
);

-- Translation drafts: "value" is the published text, "draft_value" is an edit waiting to be published.
ALTER TABLE translations ADD COLUMN draft_value TEXT;
