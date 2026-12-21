-- Example ad on the customer website "Promote my business" form: Super Admin can change its words and photo.
-- Undo (only if needed): DELETE FROM system_settings WHERE setting_key LIKE 'ads.example_%';
INSERT INTO system_settings (setting_key, value, value_type, category, description) VALUES
('ads.example_title', 'Sri Sai Sweets, Kakinada', 'STRING', 'ADS', 'Example ad on the "Promote my business" form: the title (max 60 letters).'),
('ads.example_line', 'Kaja & pootharekulu, 10% off on 1 kg', 'STRING', 'ADS', 'Example ad: the one line under the title (max 100 letters).'),
('ads.example_tap', 'WhatsApp', 'STRING', 'ADS', 'Example ad: what opens when tapped, shown in the tips (WhatsApp, Call, Website or Google Maps).'),
('ads.example_image', '-', 'STRING', 'ADS', 'Example ad photo: a https:// link or an uploaded ad photo link. "-" = the built-in sweet shop drawing.');
