-- A driver adds a vehicle and uploads its papers before sending the registration for review (31-Dec-2026).
-- Undo (only if needed): DELETE FROM system_settings WHERE setting_key = 'driver.signup.vehicle_required';
INSERT INTO system_settings (setting_key, value, value_type, category, description) VALUES
('driver.signup.vehicle_required', 'true', 'BOOLEAN', 'LAUNCH', 'true = a driver must add a vehicle and upload its papers before submitting for review. false = the vehicle can be added later.')
ON CONFLICT (setting_key) DO NOTHING;
