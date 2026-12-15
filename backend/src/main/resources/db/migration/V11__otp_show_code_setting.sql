-- TEST mode sends no SMS. This switch lets the sign-in screens (app, admin, operator, customer website) show the
-- code to the person who asked for it, so testers do not need the Verification Codes page. Super Admin can turn it
-- off in System Configuration (category AUTH). It has no effect in production: TEST mode never runs there.
-- Rollback: DELETE FROM system_settings WHERE setting_key = 'otp.show_code_on_screen';
INSERT INTO system_settings (setting_key, value, value_type, category, description) VALUES
('otp.show_code_on_screen', 'true', 'BOOLEAN', 'AUTH',
 'TEST mode only (testing/DEV servers): show the one-time code on the sign-in screen. Anyone who knows a mobile number can then sign in to that account on this server. Never works in production.')
ON CONFLICT (setting_key) DO NOTHING;
