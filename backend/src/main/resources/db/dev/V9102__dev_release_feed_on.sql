-- DEV only (31-Dec-2026, owner's ask): new APK builds are offered by themselves, no upload to Google Drive.
-- Runs once; Super Admin can change it in Admin > System Configuration > APP.
UPDATE system_settings SET value = 'https://github.com/Rajkumardunna/RideBooking/releases/latest/download/latest.json', updated_at = now()
WHERE setting_key = 'app.release_feed.url' AND value = '-';
UPDATE system_settings SET value = 'true', updated_at = now() WHERE setting_key = 'app.release_feed.enabled';
