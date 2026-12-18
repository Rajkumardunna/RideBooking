-- Splash words that Super Admin can change (Admin portal > System Configuration > category SPLASH), 18-Dec-2026.
-- Each part of the day has a headline and a line under it; the blessing list gives one line per app open.
-- "-" = the built-in English words (headline "Good morning!" etc., line "Every journey has a purpose.").
-- Read by the Android app and the customer website through /api/public/app-config (splash.text).
-- Rollback: DELETE FROM system_settings WHERE setting_key LIKE 'splash.text.%';
INSERT INTO system_settings (setting_key, value, value_type, category, description) VALUES
('splash.text.morning.greeting', '-', 'STRING', 'SPLASH', 'Splash headline in the morning (5 to 11 am). "-" = Good morning!'),
('splash.text.morning.line', '-', 'STRING', 'SPLASH', 'Splash line under the morning headline. "-" = Every journey has a purpose.'),
('splash.text.afternoon.greeting', '-', 'STRING', 'SPLASH', 'Splash headline in the afternoon (11 am to 4 pm). "-" = Good afternoon!'),
('splash.text.afternoon.line', '-', 'STRING', 'SPLASH', 'Splash line under the afternoon headline. "-" = Every journey has a purpose.'),
('splash.text.evening.greeting', '-', 'STRING', 'SPLASH', 'Splash headline in the evening (4 to 8 pm). "-" = Good evening!'),
('splash.text.evening.line', '-', 'STRING', 'SPLASH', 'Splash line under the evening headline. "-" = Every journey has a purpose.'),
('splash.text.night.greeting', '-', 'STRING', 'SPLASH', 'Splash headline at night (8 pm to 5 am). "-" = Travelling tonight?'),
('splash.text.night.line', '-', 'STRING', 'SPLASH', 'Splash line under the night headline. "-" = Every journey has a purpose.'),
('splash.text.blessings', '-', 'STRING', 'SPLASH', 'Blessing lines, a different one on every app open, separated by | (example: Travel safe | God bless your journey). "-" = the 28 built-in lines')
ON CONFLICT (setting_key) DO NOTHING;
