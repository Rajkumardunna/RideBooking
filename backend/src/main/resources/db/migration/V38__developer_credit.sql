-- "Developed by" line (25-Dec-2026): website footer, app About, Admin and Operator portals show the same text.
-- Super Admin changes it, or turns it off, in Admin > Website content > Footer.
-- Undo (only if needed): DELETE FROM system_settings WHERE setting_key LIKE 'branding.developer_credit%';
INSERT INTO system_settings (setting_key, value, value_type, category, description) VALUES
('branding.developer_credit', 'Developed by Rajkumardhunna', 'STRING', 'BRANDING', 'Developer line shown in the website footer, the app''s About box and the Admin and Operator portals (1 to 120 letters). Same text everywhere.'),
('branding.developer_credit.enabled', 'true', 'BOOLEAN', 'BRANDING', 'Show the developer line. false = it is hidden on the website, the app and the portals.')
ON CONFLICT (setting_key) DO NOTHING;
