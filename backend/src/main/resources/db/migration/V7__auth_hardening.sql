-- RideBokking V7: durable password lockout and email verification.
ALTER TABLE users ADD COLUMN failed_login_count INT NOT NULL DEFAULT 0;
ALTER TABLE users ADD COLUMN login_locked_until TIMESTAMPTZ;
ALTER TABLE users ADD COLUMN email_verified BOOLEAN NOT NULL DEFAULT FALSE;

-- Single-use email verification links. Only a SHA-256 hash of the token is stored.
CREATE TABLE email_verification_tokens (
    id          BIGSERIAL PRIMARY KEY,
    user_id     BIGINT       NOT NULL REFERENCES users(id),
    email       VARCHAR(150) NOT NULL,
    token_hash  VARCHAR(100) NOT NULL UNIQUE,
    expires_at  TIMESTAMPTZ  NOT NULL,
    consumed_at TIMESTAMPTZ,
    created_at  TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE INDEX idx_email_verif_user ON email_verification_tokens(user_id, created_at DESC);

-- OTP policy that Super Admin may change. ENV = use the server's RB_OTP_MODE. The server ignores values its
-- environment does not allow (TEST and LOG never work in production).
INSERT INTO system_settings (setting_key, value, value_type, category, description) VALUES
('otp.mode', 'ENV', 'STRING', 'AUTH', 'OTP delivery: ENV (server setting), TEST, SMS, LOG or DISABLED. TEST/LOG work only on testing/DEV servers'),
('otp.valid_minutes', '5', 'INT', 'AUTH', 'Minutes an OTP stays valid (1-30)'),
('otp.max_attempts', '5', 'INT', 'AUTH', 'Wrong OTP entries allowed per code (1-10)'),
('otp.resend_cooldown_seconds', '30', 'INT', 'AUTH', 'Seconds before a new OTP can be requested (10-600)'),
('otp.max_sends_per_hour', '5', 'INT', 'AUTH', 'OTPs per mobile number per hour (1-20)')
ON CONFLICT (setting_key) DO NOTHING;
