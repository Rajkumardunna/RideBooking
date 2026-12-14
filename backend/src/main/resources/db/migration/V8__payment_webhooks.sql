-- RideBokking V8: payment provider webhooks are processed once (idempotent by provider event id).
CREATE TABLE payment_webhook_events (
    id           BIGSERIAL PRIMARY KEY,
    provider     VARCHAR(30)  NOT NULL,
    event_id     VARCHAR(100) NOT NULL,
    event_type   VARCHAR(60)  NOT NULL,
    status       VARCHAR(20)  NOT NULL, -- PROCESSED, IGNORED, FAILED
    detail       VARCHAR(300),
    received_at  TIMESTAMPTZ  NOT NULL DEFAULT now(),
    UNIQUE (provider, event_id)
);
CREATE INDEX idx_payments_provider_order ON payments(provider_order_id);
CREATE INDEX idx_refunds_provider_refund ON refunds(provider_refund_id);
