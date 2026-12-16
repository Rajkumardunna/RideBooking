-- Super Admin decides whether City Admins may approve or reject the bus operators based in their cities.
-- On by default. When off, only Super Admin approves or rejects operators (City Admin still sees the list).
-- Changed in System Configuration (category BUS) with a reason; the change is audited.
-- Rollback: DELETE FROM system_settings WHERE setting_key = 'bus.operator_approval.city_admin';
INSERT INTO system_settings (setting_key, value, value_type, category, description) VALUES
('bus.operator_approval.city_admin', 'true', 'BOOLEAN', 'BUS',
 'City Admin may approve or reject bus operators based in their own cities. Off: only Super Admin approves operators. Suspend and reinstate are always Super Admin only.')
ON CONFLICT (setting_key) DO NOTHING;
