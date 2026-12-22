-- Security fixes (22-Dec-2026). All rules below are Super Admin settings (System Configuration > AUTH / ADS).
--  * Admin accounts never get their one-time code on the sign-in screen.
--  * Optional 2-step sign-in for admin accounts: password, then a code sent to their mobile.
--  * Changing the password signs out the person's other devices.
--  * Upload limit per person per day for ad photos, videos and payment screenshots; files never used in an ad are removed.
-- ad_uploads only records who uploaded which file and when. Files uploaded before this script are never removed.
-- Rollback: DROP TABLE ad_uploads;
--           DELETE FROM system_settings WHERE setting_key IN ('otp.show_admin_code_on_screen', 'auth.admin_two_step_enabled',
--             'auth.logout_others_on_password_change', 'ads.upload_daily_limit', 'ads.unused_upload_days');
CREATE TABLE ad_uploads (
    id         BIGSERIAL PRIMARY KEY,
    user_id    BIGINT       NOT NULL REFERENCES users(id),
    file_key   VARCHAR(200) NOT NULL UNIQUE,
    size_bytes BIGINT       NOT NULL,
    created_at TIMESTAMPTZ  NOT NULL DEFAULT now(),
    deleted_at TIMESTAMPTZ
);
CREATE INDEX idx_ad_uploads_user ON ad_uploads(user_id, created_at DESC);
CREATE INDEX idx_ad_uploads_open ON ad_uploads(created_at) WHERE deleted_at IS NULL;

INSERT INTO system_settings (setting_key, value, value_type, category, description) VALUES
('otp.show_admin_code_on_screen', 'false', 'BOOLEAN', 'AUTH',
 'TEST mode only (testing/DEV servers): also show the code on screen for Super Admin, City Admin and Support Admin accounts. Keep false: with true, anyone who knows an admin mobile number can sign in as that admin. false = read the code in Admin > Verification codes.'),
('auth.admin_two_step_enabled', 'false', 'BOOLEAN', 'AUTH',
 'Admin accounts sign in with password AND a code sent to their mobile. Can be turned on only when SMS codes really work (or the DEV code look-up key is set), so no admin is locked out.'),
('auth.logout_others_on_password_change', 'true', 'BOOLEAN', 'AUTH',
 'When someone changes their password, sign out all their other phones and browsers.'),
('ads.upload_daily_limit', '20', 'INT', 'ADS',
 'Most ad photos, videos and payment screenshots one person can upload in 24 hours (1 to 1000). Super Admin has no limit.'),
('ads.unused_upload_days', '3', 'INT', 'ADS',
 'Uploaded ad files that no ad, banner or page uses are deleted after this many days (1 to 365). 0 = never delete.')
ON CONFLICT (setting_key) DO NOTHING;
