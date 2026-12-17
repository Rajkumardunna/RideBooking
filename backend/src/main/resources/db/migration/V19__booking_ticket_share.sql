-- One ticket link + ONE QR for the whole bus booking (all seats together), next to the per-seat tickets.
-- The token is random (like booking_passengers.qr_token); the booking QR is RB_PUBLIC_CUSTOMER_WEB_URL + /b/<token>,
-- or "RBB:" + token when the customer site URL is not set. Boarding staff scanning it board every valid seat of the booking.
-- Rollback: DROP INDEX ux_bus_bookings_ticket_token; ALTER TABLE bus_bookings DROP COLUMN ticket_token;
ALTER TABLE bus_bookings ADD COLUMN ticket_token VARCHAR(64);
UPDATE bus_bookings SET ticket_token = replace(gen_random_uuid()::text, '-', '') WHERE ticket_token IS NULL;
CREATE UNIQUE INDEX ux_bus_bookings_ticket_token ON bus_bookings (ticket_token);
