-- Self-serve ads (21-Dec-2026): businesses pick a Weekly/Monthly plan on the customer website, pay by UPI to the
-- owner's UPI ID (no payment gateway), Super Admin confirms the money and approves the ad; an approved ad becomes a
-- home banner for its dates. Banner cards also get a one-line text, a button word and a view count.
-- Rollback: DROP TABLE advertiser_ads; DROP TABLE ad_plans;
--           ALTER TABLE home_banners DROP COLUMN subtitle, DROP COLUMN button_label, DROP COLUMN view_count, DROP COLUMN advertiser_ad_id;
--           DELETE FROM system_settings WHERE setting_key LIKE 'ads.%';
ALTER TABLE home_banners ADD COLUMN subtitle         VARCHAR(160);
ALTER TABLE home_banners ADD COLUMN button_label     VARCHAR(30);
ALTER TABLE home_banners ADD COLUMN view_count       BIGINT NOT NULL DEFAULT 0;
ALTER TABLE home_banners ADD COLUMN advertiser_ad_id BIGINT;

CREATE TABLE ad_plans (
    id         BIGSERIAL PRIMARY KEY,
    name       VARCHAR(40)   NOT NULL,
    days       INT           NOT NULL CHECK (days BETWEEN 1 AND 366),
    price      NUMERIC(10,2) NOT NULL CHECK (price >= 0),
    active     BOOLEAN       NOT NULL DEFAULT TRUE,
    sort_order INT           NOT NULL DEFAULT 0,
    created_at TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ
);
INSERT INTO ad_plans (name, days, price, sort_order) VALUES ('Weekly', 7, 499, 1), ('Monthly', 30, 1499, 2);

CREATE TABLE advertiser_ads (
    id                   BIGSERIAL PRIMARY KEY,
    user_id              BIGINT        NOT NULL REFERENCES users(id),
    business_name        VARCHAR(120)  NOT NULL,
    contact_phone        VARCHAR(20)   NOT NULL,
    title                VARCHAR(120)  NOT NULL,
    subtitle             VARCHAR(160),
    image_url            VARCHAR(500)  NOT NULL,
    link_type            VARCHAR(12)   NOT NULL DEFAULT 'NONE',
    link_value           VARCHAR(500),
    city_id              BIGINT REFERENCES cities(id),
    plan_id              BIGINT REFERENCES ad_plans(id),
    plan_name            VARCHAR(40)   NOT NULL,
    days                 INT           NOT NULL,
    start_date           DATE          NOT NULL,
    end_date             DATE          NOT NULL,
    price                NUMERIC(10,2) NOT NULL,
    gst_percent          NUMERIC(5,2)  NOT NULL DEFAULT 0,
    gst_amount           NUMERIC(10,2) NOT NULL DEFAULT 0,
    total                NUMERIC(10,2) NOT NULL,
    payment_status       VARCHAR(12)   NOT NULL DEFAULT 'UNPAID',
    payment_utr          VARCHAR(40),
    payment_app          VARCHAR(30),
    payment_proof        VARCHAR(60),
    payment_submitted_at TIMESTAMPTZ,
    payment_checked_by   BIGINT,
    payment_checked_at   TIMESTAMPTZ,
    payment_note         VARCHAR(200),
    review_status        VARCHAR(12)   NOT NULL DEFAULT 'PENDING',
    reject_reason        VARCHAR(200),
    reviewed_by          BIGINT,
    reviewed_at          TIMESTAMPTZ,
    banner_id            BIGINT REFERENCES home_banners(id),
    created_at           TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_at           TIMESTAMPTZ
);
CREATE INDEX idx_advertiser_ads_user ON advertiser_ads(user_id, id DESC);
CREATE INDEX idx_advertiser_ads_status ON advertiser_ads(payment_status, review_status);

INSERT INTO system_settings (setting_key, value, value_type, category, description) VALUES
('ads.self_serve_enabled', 'true', 'BOOLEAN', 'ADS', 'Customer website "Promote my business": businesses can buy Weekly/Monthly ad plans. false = page says advertising is closed.'),
('ads.upi_id', '-', 'STRING', 'ADS', 'UPI ID that receives ad payments, for example yourname@ybl. "-" = not set (advertisers cannot pay yet).'),
('ads.upi_name', '-', 'STRING', 'ADS', 'Name shown in the UPI app when paying (as in the bank). "-" = RideBooking.'),
('ads.gst_enabled', 'false', 'BOOLEAN', 'ADS', 'Add GST on ad plans. false = no GST line (default).'),
('ads.gst_percent', '18', 'DECIMAL', 'ADS', 'GST % added on ad plans when ads.gst_enabled is true.')
ON CONFLICT (setting_key) DO NOTHING;
