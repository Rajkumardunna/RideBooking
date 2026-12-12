-- Bus trips can be hidden from customers (unpublished) without cancelling them.
-- Existing trips stay published, so nothing changes for them.
ALTER TABLE bus_trips ADD COLUMN published BOOLEAN NOT NULL DEFAULT TRUE;

-- LocalRide service hours per city and vehicle type. Both empty = open all day.
ALTER TABLE fare_configs ADD COLUMN service_start TIME;
ALTER TABLE fare_configs ADD COLUMN service_end TIME;

-- App update notice. Super Admin fills these in after each release; "-" means not set.
INSERT INTO system_settings (setting_key, value, value_type, category, description) VALUES
('app.latest_version', '0.1.0', 'STRING', 'APP', 'Newest app version, like 0.2.0. Apps older than this show an update notice'),
('app.latest_build', '1', 'INT', 'APP', 'Build number of the newest app (must go up with every release)'),
('app.release_notes', '-', 'STRING', 'APP', 'What is new in the newest app version (shown in the update notice)'),
('app.apk_url', '-', 'STRING', 'APP', 'Download link of the newest APK. Must start with https:// (http:// is allowed in the testing environment only)'),
('app.apk_sha256', '-', 'STRING', 'APP', 'SHA-256 checksum of the newest APK (64 letters and digits), shown to users so they can check the file')
ON CONFLICT (setting_key) DO NOTHING;
