-- Website texts changed by Super Admin (Admin > Website content): home page sections, footer, About, Contact,
-- FAQ, Terms, Privacy, Cancellation & Refund and Service Delivery pages.
-- Only CHANGED texts are stored; the default text lives with the website (customer-web/src/content/siteContent.ts),
-- so an empty table means "show the built-in text". One row per text and language (English 'en' is the fallback).
-- Rollback: DROP TABLE site_content;
CREATE TABLE site_content (
    id          BIGSERIAL PRIMARY KEY,
    content_key VARCHAR(80)  NOT NULL,
    lang        VARCHAR(10)  NOT NULL DEFAULT 'en',
    body        TEXT         NOT NULL,
    updated_by  BIGINT,
    updated_at  TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT uq_site_content_key_lang UNIQUE (content_key, lang)
);
