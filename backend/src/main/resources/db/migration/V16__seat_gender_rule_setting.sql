-- Seat neighbour rule for bus bookings: a passenger is never seated right next to a stranger of the other gender
-- (people in the same booking may sit together in any mix). On by default; Super Admin can switch it off in
-- System Configuration (category BUS) with a reason; the change is audited.
-- Rollback: DELETE FROM system_settings WHERE setting_key = 'bus.seat_gender_rule';
INSERT INTO system_settings (setting_key, value, value_type, category, description) VALUES
('bus.seat_gender_rule', 'true', 'BOOLEAN', 'BUS',
 'Seat neighbour rule: a seat or berth right next to a woman from another booking is only for a woman, and next to a man only for a man. People in the same booking may sit together.')
ON CONFLICT (setting_key) DO NOTHING;
