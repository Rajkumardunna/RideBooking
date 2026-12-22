-- Birthday offer: 50% off one bus ticket on the customer's birthday (OFF until Super Admin turns it on), and the
-- date of birth asked at sign-up. Super Admin controls every value and text in Admin > System Configuration (category BIRTHDAY).
-- users.date_of_birth, bus_bookings.birthday_discount and the first bus.birthday.* settings already exist (V1, V2, V2_1).
-- Rollback: ALTER TABLE users DROP COLUMN date_of_birth_set_at;
--           ALTER TABLE bus_bookings DROP COLUMN birthday_year, DROP COLUMN birthday_tickets, DROP COLUMN birthday_paid_by;
--           ALTER TABLE booking_passengers DROP COLUMN birthday_topup; ALTER TABLE operator_settlements DROP COLUMN birthday_topup;
--           DELETE FROM system_settings WHERE setting_key LIKE 'account.dob.%' OR (setting_key LIKE 'bus.birthday.%' AND setting_key NOT IN
--             ('bus.birthday.enabled','bus.birthday.percent','bus.birthday.max_discount','bus.birthday.budget_total','bus.birthday.budget_used'));

-- When the customer saved the date of birth (null = before this version).
ALTER TABLE users ADD COLUMN date_of_birth_set_at TIMESTAMPTZ;

-- Which year's birthday the discount was for, how many tickets of that birthday it used up (0 = given back), and who pays it.
ALTER TABLE bus_bookings ADD COLUMN birthday_year    INT;
ALTER TABLE bus_bookings ADD COLUMN birthday_tickets INT         NOT NULL DEFAULT 0;
ALTER TABLE bus_bookings ADD COLUMN birthday_paid_by VARCHAR(10) NOT NULL DEFAULT 'OPERATOR';
UPDATE bus_bookings SET birthday_tickets = 1, birthday_year = EXTRACT(YEAR FROM created_at AT TIME ZONE 'Asia/Kolkata')::INT WHERE birthday_discount > 0;

-- Part of the birthday discount that RideBooking pays to the operator for this ticket (goes down with a refund).
ALTER TABLE booking_passengers   ADD COLUMN birthday_topup NUMERIC(12,2) NOT NULL DEFAULT 0;
ALTER TABLE operator_settlements ADD COLUMN birthday_topup NUMERIC(12,2) NOT NULL DEFAULT 0;

UPDATE system_settings SET description = 'Birthday offer on bus tickets. false = off (default), true = on.' WHERE setting_key = 'bus.birthday.enabled';
UPDATE system_settings SET description = 'Birthday discount % on each birthday ticket (0-100).' WHERE setting_key = 'bus.birthday.percent';
UPDATE system_settings SET description = 'Most Rs off per birthday ticket. 0 = no maximum.' WHERE setting_key = 'bus.birthday.max_discount';
UPDATE system_settings SET description = 'Total Rs you allow for birthday discounts; the offer stops when it is used up. 0 = no limit.' WHERE setting_key = 'bus.birthday.budget_total';
UPDATE system_settings SET description = 'Budget already used (kept by the system). Set to 0 to start a new budget.' WHERE setting_key = 'bus.birthday.budget_used';

INSERT INTO system_settings (setting_key, value, value_type, category, description) VALUES
('bus.birthday.window', 'DAY', 'STRING', 'BIRTHDAY', 'When the offer works: DAY (only on the birthday) or MONTH (the whole birthday month).'),
('bus.birthday.date_used', 'BOOKING', 'STRING', 'BIRTHDAY', 'Which date must be the birthday: BOOKING (the day the customer books) or TRAVEL (the day the bus leaves).'),
('bus.birthday.tickets', '1', 'INT', 'BIRTHDAY', 'How many tickets get the discount for each birthday (1-20). The highest-priced seats are used.'),
('bus.birthday.min_days_after_dob', '0', 'INT', 'BIRTHDAY', 'Days to wait after the date of birth is saved before the offer works (0-365). 0 = at once. 1 or more stops people typing today''s date just to get the discount.'),
('bus.birthday.paid_by', 'PLATFORM', 'STRING', 'BIRTHDAY', 'Who pays the discount: PLATFORM (RideBooking adds it back in the operator settlement) or OPERATOR (the operator gets less).'),
('bus.birthday.return_on_customer_cancel', 'false', 'BOOLEAN', 'BIRTHDAY', 'Customer cancels the whole booking: true = the birthday offer can be used again, false = it stays used.'),
('bus.birthday.return_on_admin_cancel', 'true', 'BOOLEAN', 'BIRTHDAY', 'Admin cancels the whole booking: true = the birthday offer can be used again.'),
('bus.birthday.return_on_trip_cancel', 'true', 'BOOLEAN', 'BIRTHDAY', 'The bus trip is cancelled: true = the birthday offer can be used again.'),
('bus.birthday.label', 'Birthday discount', 'STRING', 'BIRTHDAY', 'Name of the discount line on the fare and booking.'),
('bus.birthday.fare_note', 'Happy birthday! Your birthday discount is applied.', 'STRING', 'BIRTHDAY', 'Message under the fare when the discount is applied. {name}, {percent}, {upto} (the maximum, e.g. "(up to Rs 300)") and {tickets} are filled in. "-" = no message.'),
('bus.birthday.signup_note', 'Get {percent}% off one bus ticket on your birthday{upto}.', 'STRING', 'BIRTHDAY', 'Shown under Date of birth while the offer is on. {percent}, {upto} and {tickets} are filled in. "-" = no message.'),
('bus.birthday.banner_title', 'Happy birthday, {name}!', 'STRING', 'BIRTHDAY', 'Home page card title for a customer who can use the offer now. "-" = no card.'),
('bus.birthday.banner_text', 'Your gift: {percent}% off one bus ticket{upto}. It is applied by itself when you book.', 'STRING', 'BIRTHDAY', 'Home page card text for a customer who can use the offer now. "-" = no text.'),
('bus.birthday.add_dob_title', 'Get a birthday gift', 'STRING', 'BIRTHDAY', 'Home page card title for a signed-in customer without a date of birth. "-" = no card.'),
('bus.birthday.add_dob_text', 'Add your date of birth and get {percent}% off one bus ticket on your birthday{upto}.', 'STRING', 'BIRTHDAY', 'Home page card text for a signed-in customer without a date of birth. "-" = no text.'),
('account.dob.signup', 'OPTIONAL', 'STRING', 'BIRTHDAY', 'Date of birth at sign-up: OPTIONAL, REQUIRED or OFF (not asked). Use REQUIRED only when customers have the new app: older apps do not ask for it and could not sign up.'),
('account.dob.locked', 'true', 'BOOLEAN', 'BIRTHDAY', 'true = once saved, the customer cannot change the date of birth; Super Admin or Support Admin can correct it in Customers.'),
('account.dob.locked_note', 'To correct your date of birth, please contact support.', 'STRING', 'BIRTHDAY', 'Shown to the customer when the date of birth is locked.')
ON CONFLICT (setting_key) DO NOTHING;
