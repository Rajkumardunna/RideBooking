-- Developer line: the brand name is "isA617" (28-Dec-2026). A text Super Admin already changed is kept.
-- Super Admin changes it in Admin > Website content > Footer.
-- Undo (only if needed): set branding.developer_credit back in Admin.
UPDATE system_settings SET value = 'Developed by isA617', updated_at = now()
WHERE setting_key = 'branding.developer_credit' AND value = 'Developed by Rajkumardhunna';
