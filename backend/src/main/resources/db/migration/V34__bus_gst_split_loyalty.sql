-- Bus tickets: GST on the ticket fare (OFF by default) and CGST + SGST / IGST lines for ticket GST and convenience-fee GST.
-- Super Admin controls every value in Admin > System Configuration (category BUS_FEES).
-- Ticket GST is collected by RideBooking to pay the government: it is kept apart from booking_passengers.paid_amount,
-- so operator settlements never include it.
-- Rollback: ALTER TABLE bus_bookings DROP COLUMN fee_gst_split, DROP COLUMN ticket_gst_split, DROP COLUMN ticket_gst_percent, DROP COLUMN ticket_gst_amount;
--           ALTER TABLE booking_passengers DROP COLUMN ticket_gst_share, DROP COLUMN ticket_gst_refund_amount;
--           ALTER TABLE bus_operators DROP COLUMN charges_own_gst;
--           DELETE FROM system_settings WHERE setting_key LIKE 'bus.ticket_gst.%' OR setting_key LIKE 'bus.gst.%' OR setting_key IN ('bus.fee_gst.split', 'bus.loyalty.reset_after_use', 'bus.loyalty.reset_note');
--           UPDATE system_settings SET value = '365' WHERE setting_key = 'bus.loyalty.expiry_days' AND value = '30';
ALTER TABLE bus_bookings ADD COLUMN fee_gst_split      VARCHAR(12)   NOT NULL DEFAULT 'SINGLE';
ALTER TABLE bus_bookings ADD COLUMN ticket_gst_split   VARCHAR(12)   NOT NULL DEFAULT 'SINGLE';
ALTER TABLE bus_bookings ADD COLUMN ticket_gst_percent NUMERIC(5,2)  NOT NULL DEFAULT 0;
ALTER TABLE bus_bookings ADD COLUMN ticket_gst_amount  NUMERIC(12,2) NOT NULL DEFAULT 0;

ALTER TABLE booking_passengers ADD COLUMN ticket_gst_share         NUMERIC(12,2) NOT NULL DEFAULT 0;
ALTER TABLE booking_passengers ADD COLUMN ticket_gst_refund_amount NUMERIC(12,2) NOT NULL DEFAULT 0;

-- true = the operator charges and pays its own GST (e.g. it is a company): RideBooking adds no ticket GST on its buses.
ALTER TABLE bus_operators ADD COLUMN charges_own_gst BOOLEAN NOT NULL DEFAULT FALSE;

INSERT INTO system_settings (setting_key, value, value_type, category, description) VALUES
('bus.fee_gst.split', 'CGST_SGST', 'STRING', 'BUS_FEES', 'How GST on the convenience fee is shown: SINGLE (one GST line), CGST_SGST (half central + half state), IGST, or AUTO (boarding city in your home state = CGST + SGST, other state = IGST).'),
('bus.ticket_gst.enabled', 'false', 'BOOLEAN', 'BUS_FEES', 'Add GST on the bus ticket fare. Ask your CA before turning this on. false = no ticket GST (default). Operators marked "charges its own GST" are skipped.'),
('bus.ticket_gst.percent', '5', 'DECIMAL', 'BUS_FEES', 'GST % added on the ticket fare when bus.ticket_gst.enabled is true (0-28).'),
('bus.ticket_gst.applies_to', 'ALL', 'STRING', 'BUS_FEES', 'Which buses get ticket GST: ALL, AC (only AC buses) or NON_AC.'),
('bus.ticket_gst.base', 'AFTER_DISCOUNT', 'STRING', 'BUS_FEES', 'Ticket GST is worked out on: AFTER_DISCOUNT (fare minus offers and reward points) or FULL_FARE.'),
('bus.ticket_gst.split', 'AUTO', 'STRING', 'BUS_FEES', 'How ticket GST is shown: AUTO (boarding city in your home state = CGST + SGST, other state = IGST), CGST_SGST, IGST or SINGLE (one GST line).'),
('bus.ticket_gst.label', 'ticket fare', 'STRING', 'BUS_FEES', 'Words after the tax name on the ticket GST lines, e.g. "ticket fare" gives "CGST 2.5% on ticket fare".'),
('bus.gst.home_state', '-', 'STRING', 'BUS_FEES', 'Your GST home state for AUTO, spelled as in Admin > Cities, e.g. Andhra Pradesh. "-" = not set: AUTO shows CGST + SGST.'),
('bus.gst.cgst_label', 'CGST', 'STRING', 'BUS_FEES', 'Name of the central GST line.'),
('bus.gst.sgst_label', 'SGST', 'STRING', 'BUS_FEES', 'Name of the state GST line.'),
('bus.gst.igst_label', 'IGST', 'STRING', 'BUS_FEES', 'Name of the GST line for another state.')
ON CONFLICT (setting_key) DO NOTHING;

-- Reward points (owner, 22-Dec-2026): short life, and using points starts the count again from zero.
-- 365 was the first default; a value Super Admin already changed is kept. Points already earned keep their own date.
UPDATE system_settings SET value = '30' WHERE setting_key = 'bus.loyalty.expiry_days' AND value = '365';
INSERT INTO system_settings (setting_key, value, value_type, category, description) VALUES
('bus.loyalty.reset_after_use', 'true', 'BOOLEAN', 'LOYALTY', 'true = after a paid booking that used points, the points still left are cleared and earning starts again from zero. false = left-over points stay until they expire.'),
('bus.loyalty.reset_note', 'Your other {left} points are cleared after this payment and you start earning again from zero.', 'STRING', 'LOYALTY', 'Shown on the fare before payment when left-over points will be cleared. {left} = how many. "-" = no message.')
ON CONFLICT (setting_key) DO NOTHING;

-- Example ad: the owner's sample names (Nissy, Pothavaram). Values Super Admin already changed are kept.
UPDATE system_settings SET value = 'Nissy HomeFood, Pothavaram' WHERE setting_key = 'ads.example_title' AND value = 'Sri Sai Sweets, Kakinada';
UPDATE system_settings SET value = 'Pootharekulu, 10% off on 1 kg' WHERE setting_key = 'ads.example_line' AND value = 'Kaja & pootharekulu, 10% off on 1 kg';
