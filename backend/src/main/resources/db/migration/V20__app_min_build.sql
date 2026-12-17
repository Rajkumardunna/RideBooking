-- Force update by build number. Apps with a build number lower than this must update before they can be used
-- (the update notice then has no "Later" button). 0 = no forced update. The build number of each APK is the
-- GitHub "RideBooking DEV Build" run number (shown in the run summary and in SHA256.txt).
-- Rollback: DELETE FROM system_settings WHERE setting_key = 'app.min_build';
INSERT INTO system_settings (setting_key, value, value_type, category, description) VALUES
('app.min_build', '0', 'INT', 'APP',
 'Lowest app build number that may still be used. Older apps must update (no "Later" button). 0 = no forced update.')
ON CONFLICT (setting_key) DO NOTHING;
