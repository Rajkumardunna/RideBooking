-- BookTheBus default settings and default cancellation tiers. Admin can change all of them.
INSERT INTO system_settings (setting_key, value, value_type, category, description) VALUES
('bus.seat_lock.minutes', '10', 'INT', 'BUS', 'How long selected seats are held for one customer before payment'),
('bus.max_seats_per_booking', '6', 'INT', 'BUS', 'Maximum seats in one booking'),
('bus.pricing.min_multiplier', '0.70', 'DECIMAL', 'BUS_PRICING', 'Dynamic price can never go below base fare x this value'),
('bus.pricing.max_multiplier', '1.50', 'DECIMAL', 'BUS_PRICING', 'Dynamic price can never go above base fare x this value'),
('bus.commission.percent', '10', 'DECIMAL', 'BUS', 'Platform commission on operator ticket revenue (used in settlements)'),
('bus.reminder.minutes_before', '60', 'INT', 'BUS', 'Boarding reminder is sent this many minutes before departure'),
('bus.resale.enabled', 'true', 'BOOLEAN', 'BUS_RESALE', 'Ticket resale marketplace on/off'),
('bus.resale.fee_percent', '5', 'DECIMAL', 'BUS_RESALE', 'Platform fee taken from the resale price'),
('bus.resale.min_price_percent', '50', 'DECIMAL', 'BUS_RESALE', 'Lowest resale price as % of the original fare'),
('bus.resale.max_price_percent', '100', 'DECIMAL', 'BUS_RESALE', 'Highest resale price as % of the original fare (never above 100)'),
('bus.resale.close_minutes_before', '0', 'INT', 'BUS_RESALE', 'Resale closes this many minutes before departure (0 = until departure)'),
('bus.resale.buyer_hold_minutes', '10', 'INT', 'BUS_RESALE', 'A listing is held for one buyer this long while they pay'),
('bus.waitlist.enabled', 'true', 'BOOLEAN', 'BUS_WAITLIST', 'Waitlist on/off'),
('bus.waitlist.accept_minutes', '30', 'INT', 'BUS_WAITLIST', 'Time a waitlisted customer gets to pay after a seat is offered'),
('bus.loyalty.earn_percent', '1', 'DECIMAL', 'LOYALTY', 'Points earned = this % of the amount paid (1 point = Rs 1)'),
('bus.loyalty.max_redeem_percent', '20', 'DECIMAL', 'LOYALTY', 'Points can pay at most this % of a booking'),
('bus.loyalty.expiry_days', '365', 'INT', 'LOYALTY', 'Earned points expire after this many days'),
('bus.loyalty.referral_points', '100', 'INT', 'LOYALTY', 'Points to the referrer after the new user''s first confirmed booking'),
('bus.birthday.enabled', 'false', 'BOOLEAN', 'BIRTHDAY', 'Birthday-month discount. OFF at launch: Admin enables when the business is ready'),
('bus.birthday.percent', '50', 'DECIMAL', 'BIRTHDAY', 'Birthday discount % on one ticket'),
('bus.birthday.max_discount', '300', 'DECIMAL', 'BIRTHDAY', 'Maximum birthday discount per ticket (Rs)'),
('bus.birthday.budget_total', '0', 'DECIMAL', 'BIRTHDAY', 'Total budget for birthday discounts (Rs). 0 = no budget'),
('bus.birthday.budget_used', '0', 'DECIMAL', 'BIRTHDAY', 'Budget already used (updated by the system)'),
('bus.insurance.enabled', 'false', 'BOOLEAN', 'INSURANCE', 'Travel insurance. Stays OFF until an authorised insurance partner is integrated');

-- Platform default refund tiers (operators may set their own).
INSERT INTO cancellation_rules (operator_id, hours_before_min, refund_percent) VALUES
(NULL, 48, 90),
(NULL, 24, 75),
(NULL, 12, 50),
(NULL, 4, 25),
(NULL, 0, 0);
