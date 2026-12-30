-- DEV only (30-Dec-2026, owner's ask): start with customer booking OFF, so DEV shows only driver and bus operator sign-up.
-- Runs once; Super Admin turns it on again in Admin > Launch offer.
UPDATE system_settings SET value = 'false', updated_at = now() WHERE setting_key = 'customer.booking.enabled';
