-- One switch for all banner ads (22-Dec-2026): Admin > Banner Ads > "Turn off all ads".
-- false = /api/public/banners returns an empty list, so the app and website homes show no ads.
-- Each banner keeps its own Active setting and dates.
-- Undo (only if needed): DELETE FROM system_settings WHERE setting_key = 'ads.banners_enabled';
INSERT INTO system_settings (setting_key, value, value_type, category, description) VALUES
('ads.banners_enabled', 'true', 'BOOLEAN', 'ADS', 'All banner ads (top banner and Offers row, app and website). false = no ad is shown anywhere; each banner keeps its own on/off.');
