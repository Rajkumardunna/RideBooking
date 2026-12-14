-- Central branding text and splash animation settings (Super Admin → System Configuration, reason + audit log).
-- "-" means "use the app's built-in text in the user's language" (English, Telugu, Hindi), so a value set here
-- overrides every language; a ".te" / ".hi" key overrides one language only.
-- Rollback: these rows are read with built-in defaults, so deleting them is safe (DELETE ... WHERE category IN ('BRANDING','SPLASH')).
INSERT INTO system_settings (setting_key, value, value_type, category, description) VALUES
('branding.app_name', 'RideBokking', 'STRING', 'BRANDING', 'Brand name shown on the splash and welcome screens'),
('branding.tagline', '-', 'STRING', 'BRANDING', 'Main tagline. "-" = built-in "Every journey has a purpose." in each language'),
('branding.tagline.te', '-', 'STRING', 'BRANDING', 'Main tagline in Telugu only ("-" = use branding.tagline)'),
('branding.tagline.hi', '-', 'STRING', 'BRANDING', 'Main tagline in Hindi only ("-" = use branding.tagline)'),
('branding.devotional', '-', 'STRING', 'BRANDING', 'Devotional line. "-" = built-in "May God''s blessings travel with you."'),
('branding.devotional.te', '-', 'STRING', 'BRANDING', 'Devotional line in Telugu only'),
('branding.devotional.hi', '-', 'STRING', 'BRANDING', 'Devotional line in Hindi only'),
('branding.devotional.enabled', 'true', 'BOOLEAN', 'BRANDING', 'Show the devotional line on the splash screen'),
('branding.journey_tagline', '-', 'STRING', 'BRANDING', 'Closing line. "-" = built-in "YOUR JOURNEY. YOUR DESTINATION."'),
('branding.journey_tagline.te', '-', 'STRING', 'BRANDING', 'Closing line in Telugu only'),
('branding.journey_tagline.hi', '-', 'STRING', 'BRANDING', 'Closing line in Hindi only'),
('splash.animation.enabled', 'true', 'BOOLEAN', 'SPLASH', 'Play the "Journey Begins" splash animation'),
('splash.animation.duration_ms', '2600', 'INT', 'SPLASH', 'Length of the full animation in milliseconds (1500-6000). Startup never waits for it'),
('splash.animation.vehicles', 'CAR,BUS,BIKE,AUTO', 'STRING', 'SPLASH', 'Vehicles in order, comma-separated, from CAR, BUS, BIKE, AUTO'),
('splash.animation.route_style', 'DASHED', 'STRING', 'SPLASH', 'Route line style: DASHED, SOLID or GLOW'),
('splash.animation.reduced_motion', 'STATIC', 'STRING', 'SPLASH', 'When the phone asks for less motion: STATIC (no movement) or FADE (fade-in only)'),
('splash.animation.low_end_fallback', 'SIMPLE', 'STRING', 'SPLASH', 'Slow phones (frames dropping): SIMPLE (logo glow + text) or STATIC')
ON CONFLICT (setting_key) DO NOTHING;
