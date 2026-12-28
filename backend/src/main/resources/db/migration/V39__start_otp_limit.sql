-- LocalRide start OTP: wrong tries are counted and limited (28-Dec-2026).
-- Super Admin changes the limits in Admin > Settings (LOCALRIDE).
-- Undo (only if needed): ALTER TABLE local_rides DROP COLUMN otp_failed_count, DROP COLUMN otp_blocked_until;
--                        DELETE FROM system_settings WHERE setting_key LIKE 'localride.start_otp.%';
ALTER TABLE local_rides ADD COLUMN otp_failed_count INT NOT NULL DEFAULT 0;
ALTER TABLE local_rides ADD COLUMN otp_blocked_until TIMESTAMPTZ;

INSERT INTO system_settings (setting_key, value, value_type, category, description) VALUES
('localride.start_otp.max_attempts', '5', 'INT', 'LOCALRIDE', 'Wrong start OTPs a driver may type before a wait (1 to 20)'),
('localride.start_otp.wait_minutes', '2', 'INT', 'LOCALRIDE', 'Minutes the driver waits after too many wrong start OTPs (1 to 60)')
ON CONFLICT (setting_key) DO NOTHING;
