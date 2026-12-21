-- Bus tickets: convenience fee and GST on that fee. Both OFF by default; Super Admin controls every value
-- in Admin > Settings (category BUS_FEES). The fee and its GST belong to RideBooking: they are kept apart from
-- booking_passengers.paid_amount, so operator settlements (paid - refunds - commission) never include them.
-- Rollback: ALTER TABLE bus_bookings DROP COLUMN convenience_fee, DROP COLUMN fee_gst_percent, DROP COLUMN fee_gst_amount;
--           ALTER TABLE booking_passengers DROP COLUMN fee_share, DROP COLUMN fee_gst_share, DROP COLUMN fee_refund_amount;
--           DELETE FROM system_settings WHERE category = 'BUS_FEES';
ALTER TABLE bus_bookings ADD COLUMN convenience_fee NUMERIC(12,2) NOT NULL DEFAULT 0;
ALTER TABLE bus_bookings ADD COLUMN fee_gst_percent NUMERIC(5,2)  NOT NULL DEFAULT 0;
ALTER TABLE bus_bookings ADD COLUMN fee_gst_amount  NUMERIC(12,2) NOT NULL DEFAULT 0;

-- Each ticket's part of the fee and its GST (used for partial cancellations) and the fee money refunded.
ALTER TABLE booking_passengers ADD COLUMN fee_share         NUMERIC(12,2) NOT NULL DEFAULT 0;
ALTER TABLE booking_passengers ADD COLUMN fee_gst_share     NUMERIC(12,2) NOT NULL DEFAULT 0;
ALTER TABLE booking_passengers ADD COLUMN fee_refund_amount NUMERIC(12,2) NOT NULL DEFAULT 0;

INSERT INTO system_settings (setting_key, value, value_type, category, description) VALUES
('bus.convenience_fee.enabled', 'false', 'BOOLEAN', 'BUS_FEES', 'Add a convenience fee to bus tickets booked on the app and website. false = no fee (default).'),
('bus.convenience_fee.type', 'PER_SEAT', 'STRING', 'BUS_FEES', 'How the fee is worked out: PER_SEAT (Rs per seat), PER_BOOKING (Rs once per booking) or PERCENT (% of the seat fares).'),
('bus.convenience_fee.value', '0', 'DECIMAL', 'BUS_FEES', 'Fee amount: Rs for PER_SEAT / PER_BOOKING, or % for PERCENT (e.g. 2 = 2%).'),
('bus.convenience_fee.min', '0', 'DECIMAL', 'BUS_FEES', 'Smallest fee per booking in Rs (mainly for PERCENT). 0 = no minimum.'),
('bus.convenience_fee.max', '0', 'DECIMAL', 'BUS_FEES', 'Largest fee per booking in Rs. 0 = no maximum.'),
('bus.convenience_fee.label', 'Convenience fee', 'STRING', 'BUS_FEES', 'Name of the fee line shown to customers on the fare, booking and ticket.'),
('bus.convenience_fee.note', '-', 'STRING', 'BUS_FEES', 'Small note shown under the fare when the fee is on, e.g. "Covers online payment charges". "-" = no note.'),
('bus.convenience_fee.refund_on_customer_cancel', 'false', 'BOOLEAN', 'BUS_FEES', 'Customer cancels a ticket: refund the fee (and its GST) at the same refund % as the ticket. false = fee is not refunded.'),
('bus.convenience_fee.refund_on_trip_cancel', 'true', 'BOOLEAN', 'BUS_FEES', 'Operator or Admin cancels the whole trip: refund the fee (and its GST) in full. false = fee is not refunded.'),
('bus.convenience_fee.refund_on_admin_cancel', 'true', 'BOOLEAN', 'BUS_FEES', 'Admin cancels tickets (override): refund the fee (and its GST) at the refund % the Admin chooses. false = fee is not refunded.'),
('bus.fee_gst.enabled', 'false', 'BOOLEAN', 'BUS_FEES', 'Add GST on the convenience fee (not on the seat fare). Ask your CA before turning this on. false = no GST line (default).'),
('bus.fee_gst.percent', '18', 'DECIMAL', 'BUS_FEES', 'GST % added on the convenience fee when bus.fee_gst.enabled is true (0-28).'),
('bus.fee_gst.label', 'GST', 'STRING', 'BUS_FEES', 'Name of the GST line shown to customers, e.g. "GST" or "IGST".'),
('bus.fee_gst.gstin', '-', 'STRING', 'BUS_FEES', 'Your GSTIN printed on the ticket PDF when GST is on. "-" = not printed.')
ON CONFLICT (setting_key) DO NOTHING;
