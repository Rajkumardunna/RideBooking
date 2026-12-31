-- The update notice and the download page can follow the newest published APK by themselves (31-Dec-2026).
-- Off by default. Undo (only if needed): DELETE FROM system_settings WHERE setting_key LIKE 'app.release_feed.%';
INSERT INTO system_settings (setting_key, value, value_type, category, description) VALUES
('app.release_feed.enabled', 'false', 'BOOLEAN', 'APP', 'true = every new APK build is offered to users by itself (version, build number, download link and SHA-256 are read from app.release_feed.url). false = use the typed app.latest_version, app.latest_build, app.apk_url and app.apk_sha256. Typed values with a higher build number are always used.'),
('app.release_feed.url', '-', 'STRING', 'APP', 'Link of the latest.json file that the APK build publishes. Must start with https:// (- = not set)'),
('app.release_feed.minutes', '5', 'INT', 'APP', 'How often to look for a new APK build, in minutes (1 to 1440)')
ON CONFLICT (setting_key) DO NOTHING;
