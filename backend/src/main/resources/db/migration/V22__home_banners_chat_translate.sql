-- 1) Home banner ads. Super Admin creates, edits and schedules them (Admin portal > Banner Ads). They show on the
--    customer app home and the customer website home while active and inside valid_from..valid_to.
--    city_id NULL = every city; service ALL | BUS | LOCAL_RIDE | FRIENDLY_RIDE (hidden where that service is off).
-- 2) Cache of auto-translated LocalRide chat messages (one row per message and reader language), so the
--    translation service is asked once per message and language.
-- 3) Setting chat.auto_translate (Super Admin can switch it off).
-- Rollback: DROP TABLE ride_message_translations; DROP TABLE home_banners;
--           DELETE FROM system_settings WHERE setting_key = 'chat.auto_translate';
CREATE TABLE home_banners (
    id           BIGSERIAL PRIMARY KEY,
    title        VARCHAR(120) NOT NULL,
    image_url    VARCHAR(500) NOT NULL,
    link_url     VARCHAR(500),
    advertiser   VARCHAR(120),
    city_id      BIGINT REFERENCES cities(id),
    service      VARCHAR(20)  NOT NULL DEFAULT 'ALL',
    sort_order   INT          NOT NULL DEFAULT 0,
    valid_from   TIMESTAMPTZ  NOT NULL,
    valid_to     TIMESTAMPTZ  NOT NULL,
    active       BOOLEAN      NOT NULL DEFAULT TRUE,
    click_count  BIGINT       NOT NULL DEFAULT 0,
    created_by   BIGINT,
    created_at   TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at   TIMESTAMPTZ
);
CREATE INDEX idx_home_banners_live ON home_banners(active, valid_to);

CREATE TABLE ride_message_translations (
    message_id BIGINT        NOT NULL REFERENCES ride_messages(id),
    lang       VARCHAR(5)    NOT NULL,
    body       VARCHAR(2000) NOT NULL,
    created_at TIMESTAMPTZ   NOT NULL DEFAULT now(),
    PRIMARY KEY (message_id, lang)
);

INSERT INTO system_settings (setting_key, value, value_type, category, description) VALUES
('chat.auto_translate', 'true', 'BOOLEAN', 'CHAT',
 'LocalRide chat: show each message in the reader''s app language (Telugu/Hindi/English). Quick replies are always shown in the reader''s language; typed messages need a translation service (RB_TRANSLATE_PROVIDER), otherwise the original text is shown.')
ON CONFLICT (setting_key) DO NOTHING;
