-- Launch offer (first drivers and first bus companies free), monthly prices without commission, the "Customer booking"
-- switch and "first ride free" for LocalRide customers (30-Dec-2026).
-- Super Admin changes all of it in Admin > Launch offer.
-- Undo (only if needed): DROP TABLE launch_offer_grants; ALTER TABLE operator_settlements DROP COLUMN launch_free_amount, DROP COLUMN bus_fee, DROP COLUMN bus_fee_days;
--   ALTER TABLE local_rides DROP COLUMN first_ride_free, DROP COLUMN first_ride_cap, DROP COLUMN first_ride_discount;
--   DELETE FROM system_settings WHERE category = 'LAUNCH';
CREATE TABLE launch_offer_grants (
    id          BIGSERIAL PRIMARY KEY,
    kind        VARCHAR(10) NOT NULL CHECK (kind IN ('DRIVER', 'BUS', 'OPERATOR')),
    subject_id  BIGINT      NOT NULL, -- users.id, buses.id or bus_operators.id, by kind
    operator_id BIGINT      REFERENCES bus_operators(id),
    start_at    TIMESTAMPTZ NOT NULL,
    end_at      TIMESTAMPTZ NOT NULL,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    UNIQUE (kind, subject_id)
);
CREATE INDEX idx_launch_grants_operator ON launch_offer_grants (operator_id);

-- Part of a settlement on which no commission was taken because of the launch offer.
ALTER TABLE operator_settlements ADD COLUMN launch_free_amount NUMERIC(12,2) NOT NULL DEFAULT 0;
-- Monthly fee per bus: charged for each day of the period, not for launch-offer days. bus_fee_days = buses x days charged.
ALTER TABLE operator_settlements ADD COLUMN bus_fee NUMERIC(12,2) NOT NULL DEFAULT 0;
ALTER TABLE operator_settlements ADD COLUMN bus_fee_days INT NOT NULL DEFAULT 0;

-- First ride free, promised when the ride is booked. first_ride_cap: most that is taken off (0 = the whole fare).
ALTER TABLE local_rides ADD COLUMN first_ride_free BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE local_rides ADD COLUMN first_ride_cap NUMERIC(12,2) NOT NULL DEFAULT 0;
ALTER TABLE local_rides ADD COLUMN first_ride_discount NUMERIC(12,2) NOT NULL DEFAULT 0;

-- RideBooking earns from monthly subscriptions, not from commission. An operator's own commission % stays as it is.
UPDATE system_settings SET value = '0', description = 'Platform commission on operator ticket revenue (used in settlements). 0 = monthly fee per bus only'
WHERE setting_key = 'bus.commission.percent';

-- Driver subscription per month (Admin > Subscriptions): Bike 199, Auto 299, Car 399.
UPDATE subscription_plans p SET amount = x.amount
FROM (VALUES ('BIKE', 199), ('AUTO', 299), ('CAB', 399)) AS x(vehicle_type, amount)
WHERE p.vehicle_type = x.vehicle_type AND p.active AND p.duration_days BETWEEN 28 AND 31;
INSERT INTO subscription_plans (vehicle_type, name, amount, duration_days, trial_days, active)
SELECT x.vehicle_type, x.name, x.amount, 30, 0, TRUE
FROM (VALUES ('BIKE', 'Bike monthly', 199), ('AUTO', 'Auto monthly', 299), ('CAB', 'Car monthly', 399)) AS x(vehicle_type, name, amount)
WHERE NOT EXISTS (SELECT 1 FROM subscription_plans p WHERE p.vehicle_type = x.vehicle_type AND p.active AND p.duration_days BETWEEN 28 AND 31);

INSERT INTO system_settings (setting_key, value, value_type, category, description) VALUES
('customer.booking.enabled', 'true', 'BOOLEAN', 'LAUNCH', 'true = customers can search and book. false = the app and website show only Driver sign-up and Bus operator sign-up, and new bookings are refused.'),
('launch.driver.enabled', 'true', 'BOOLEAN', 'LAUNCH', 'Launch offer for drivers. false = no new driver gets it; drivers who already have it keep it.'),
('launch.driver.slots', '999', 'INT', 'LAUNCH', 'How many drivers get the launch offer (0 to 100000)'),
('launch.driver.months.bike', '7', 'INT', 'LAUNCH', 'Free months for a Bike driver in the launch offer (1 to 60)'),
('launch.driver.months.auto', '5', 'INT', 'LAUNCH', 'Free months for an Auto driver in the launch offer (1 to 60)'),
('launch.driver.months.cab', '4', 'INT', 'LAUNCH', 'Free months for a Car driver in the launch offer (1 to 60)'),
('launch.driver.image', '-', 'STRING', 'LAUNCH', 'Picture on the driver card: uploaded photo or https link (- = built-in icon)'),
('launch.bus.enabled', 'true', 'BOOLEAN', 'LAUNCH', 'Launch offer for buses. false = no new bus gets it; buses that already have it keep it.'),
('launch.bus.slots', '25', 'INT', 'LAUNCH', 'How many buses (or bus companies) get the launch offer (0 to 100000)'),
('launch.bus.months', '3', 'INT', 'LAUNCH', 'Free months for each of them, no monthly fee (1 to 60)'),
('launch.bus.count_by', 'OPERATOR', 'STRING', 'LAUNCH', 'BUS = every bus takes one spot. OPERATOR = every bus company takes one spot and all its buses are free.'),
('launch.bus.image', '-', 'STRING', 'LAUNCH', 'Picture on the bus operator card: uploaded photo or https link (- = built-in icon)'),
('launch.page.title', 'Drive or run your bus with RideBooking', 'STRING', 'LAUNCH', 'Heading of the sign-up page shown while customer booking is off'),
('launch.page.title.te', 'RideBooking తో డ్రైవర్‌గా లేదా బస్ ఆపరేటర్‌గా చేరండి', 'STRING', 'LAUNCH', 'Heading of the sign-up page shown while customer booking is off (Telugu; - = use English)'),
('launch.page.title.hi', 'RideBooking के साथ ड्राइवर या बस ऑपरेटर बनें', 'STRING', 'LAUNCH', 'Heading of the sign-up page shown while customer booking is off (Hindi; - = use English)'),
('launch.page.text', 'We are signing up drivers and bus operators first. Customer booking opens after that.', 'STRING', 'LAUNCH', 'Line under that heading'),
('launch.page.text.te', 'ముందుగా డ్రైవర్లను, బస్ ఆపరేటర్లను చేర్చుకుంటున్నాం. ఆ తర్వాత కస్టమర్ బుకింగ్ మొదలవుతుంది.', 'STRING', 'LAUNCH', 'Line under that heading (Telugu; - = use English)'),
('launch.page.text.hi', 'पहले हम ड्राइवर और बस ऑपरेटर जोड़ रहे हैं। उसके बाद ग्राहक बुकिंग शुरू होगी।', 'STRING', 'LAUNCH', 'Line under that heading (Hindi; - = use English)'),
('launch.booking_closed', 'Customer booking is not open yet.', 'STRING', 'LAUNCH', 'Message when someone tries to book while customer booking is off'),
('launch.booking_closed.te', 'కస్టమర్ బుకింగ్ ఇంకా మొదలు కాలేదు.', 'STRING', 'LAUNCH', 'Message when someone tries to book while customer booking is off (Telugu; - = use English)'),
('launch.booking_closed.hi', 'ग्राहक बुकिंग अभी शुरू नहीं हुई है।', 'STRING', 'LAUNCH', 'Message when someone tries to book while customer booking is off (Hindi; - = use English)'),
('launch.driver.offer', 'First {slots} drivers free: Bike {bike} months, Auto {auto} months, Car {cab} months', 'STRING', 'LAUNCH', 'Driver offer line. {slots}, {left} and the free months {bike}, {auto}, {cab} are filled in from the settings'),
('launch.driver.offer.te', 'మొదటి {slots} మంది డ్రైవర్లకు ఉచితం: బైక్ {bike} నెలలు, ఆటో {auto} నెలలు, కారు {cab} నెలలు', 'STRING', 'LAUNCH', 'Driver offer line. {slots}, {left} and the free months {bike}, {auto}, {cab} are filled in from the settings (Telugu; - = use English)'),
('launch.driver.offer.hi', 'पहले {slots} ड्राइवरों के लिए मुफ़्त: बाइक {bike} महीने, ऑटो {auto} महीने, कार {cab} महीने', 'STRING', 'LAUNCH', 'Driver offer line. {slots}, {left} and the free months {bike}, {auto}, {cab} are filled in from the settings (Hindi; - = use English)'),
('launch.driver.price', 'Monthly price: Bike ₹{bike}, Auto ₹{auto}, Car ₹{cab}. No commission.', 'STRING', 'LAUNCH', 'Driver price line. {bike}, {auto} and {cab} are the monthly prices from Admin > Subscriptions'),
('launch.driver.price.te', 'నెలకు ధర: బైక్ ₹{bike}, ఆటో ₹{auto}, కారు ₹{cab}. కమిషన్ లేదు.', 'STRING', 'LAUNCH', 'Driver price line. {bike}, {auto} and {cab} are the monthly prices from Admin > Subscriptions (Telugu; - = use English)'),
('launch.driver.price.hi', 'हर महीने का दाम: बाइक ₹{bike}, ऑटो ₹{auto}, कार ₹{cab}. कोई कमीशन नहीं.', 'STRING', 'LAUNCH', 'Driver price line. {bike}, {auto} and {cab} are the monthly prices from Admin > Subscriptions (Hindi; - = use English)'),
('launch.driver.text', 'Register with your driving licence, vehicle RC and insurance. Our team checks them and approves you.', 'STRING', 'LAUNCH', 'What a driver needs for sign-up (always shown)'),
('launch.driver.text.te', 'మీ డ్రైవింగ్ లైసెన్స్, బండి RC, ఇన్సూరెన్స్‌తో రిజిస్టర్ అవ్వండి. మా టీమ్ చూసి ఆమోదిస్తుంది.', 'STRING', 'LAUNCH', 'What a driver needs for sign-up (always shown) (Telugu; - = use English)'),
('launch.driver.text.hi', 'अपने ड्राइविंग लाइसेंस, गाड़ी की RC और बीमा के साथ रजिस्टर करें। हमारी टीम जाँचकर मंज़ूरी देगी।', 'STRING', 'LAUNCH', 'What a driver needs for sign-up (always shown) (Hindi; - = use English)'),
('launch.bus.offer', 'First {slots} {who}: {months} months free', 'STRING', 'LAUNCH', 'Bus offer line. {who} becomes buses or bus companies, from launch.bus.count_by'),
('launch.bus.offer.te', 'మొదటి {slots} {who} {months} నెలలు ఉచితం', 'STRING', 'LAUNCH', 'Bus offer line. {who} becomes buses or bus companies, from launch.bus.count_by (Telugu; - = use English)'),
('launch.bus.offer.hi', 'पहली {slots} {who} के लिए {months} महीने मुफ़्त', 'STRING', 'LAUNCH', 'Bus offer line. {who} becomes buses or bus companies, from launch.bus.count_by (Hindi; - = use English)'),
('launch.bus.price', 'Monthly price: ₹{price} per bus. No commission.', 'STRING', 'LAUNCH', 'Bus price line. {price} is the monthly fee per bus'),
('launch.bus.price.te', 'నెలకు ధర: ఒక్కో బస్సుకు ₹{price}. కమిషన్ లేదు.', 'STRING', 'LAUNCH', 'Bus price line. {price} is the monthly fee per bus (Telugu; - = use English)'),
('launch.bus.price.hi', 'हर महीने का दाम: हर बस ₹{price}. कोई कमीशन नहीं.', 'STRING', 'LAUNCH', 'Bus price line. {price} is the monthly fee per bus (Hindi; - = use English)'),
('launch.bus.text', 'Register your travels and add your buses. Our team checks the details and approves you.', 'STRING', 'LAUNCH', 'What a bus operator needs for sign-up (always shown)'),
('launch.bus.text.te', 'మీ ట్రావెల్స్‌ను రిజిస్టర్ చేసి, మీ బస్సులను చేర్చండి. మా టీమ్ వివరాలు చూసి ఆమోదిస్తుంది.', 'STRING', 'LAUNCH', 'What a bus operator needs for sign-up (always shown) (Telugu; - = use English)'),
('launch.bus.text.hi', 'अपनी ट्रैवल्स रजिस्टर करें और बसें जोड़ें। हमारी टीम जानकारी जाँचकर मंज़ूरी देगी।', 'STRING', 'LAUNCH', 'What a bus operator needs for sign-up (always shown) (Hindi; - = use English)'),
('launch.counts.enabled', 'true', 'BOOLEAN', 'LAUNCH', 'Show how many drivers and bus operators signed up, on the sign-up pages'),
('launch.counts.rejected_enabled', 'true', 'BOOLEAN', 'LAUNCH', 'Also show how many were rejected'),
('launch.counts.text', '{registered} registered · {pending} in process', 'STRING', 'LAUNCH', 'Sign-up counts. {registered} = everyone who signed up, {pending} = papers not finished or waiting for approval'),
('launch.counts.text.te', '{registered} మంది రిజిస్టర్ అయ్యారు · {pending} మంది ప్రాసెస్‌లో ఉన్నారు', 'STRING', 'LAUNCH', 'Sign-up counts. {registered} = everyone who signed up, {pending} = papers not finished or waiting for approval (Telugu; - = use English)'),
('launch.counts.text.hi', '{registered} रजिस्टर हुए · {pending} प्रक्रिया में', 'STRING', 'LAUNCH', 'Sign-up counts. {registered} = everyone who signed up, {pending} = papers not finished or waiting for approval (Hindi; - = use English)'),
('launch.counts.rejected', '{rejected} rejected', 'STRING', 'LAUNCH', 'Added to the counts when rejected is shown'),
('launch.counts.rejected.te', '{rejected} మంది తిరస్కరించబడ్డారు', 'STRING', 'LAUNCH', 'Added to the counts when rejected is shown (Telugu; - = use English)'),
('launch.counts.rejected.hi', '{rejected} अस्वीकृत', 'STRING', 'LAUNCH', 'Added to the counts when rejected is shown (Hindi; - = use English)'),
('bus.subscription.monthly_fee', '599', 'DECIMAL', 'LAUNCH', 'Fee per bus per month, taken in settlements for each day (month = 30 days). Free during the launch offer. 0 = no fee'),
('bus.subscription.from', to_char(now() AT TIME ZONE 'Asia/Kolkata', 'YYYY-MM-DD'), 'STRING', 'LAUNCH', 'First day on which the monthly fee per bus is charged (YYYY-MM-DD)'),
('localride.first_ride_free.enabled', 'false', 'BOOLEAN', 'LAUNCH', 'true = the first LocalRide of each customer is free. The driver gets no money for that ride and RideBooking pays nothing.'),
('localride.first_ride_free.max_amount', '0', 'DECIMAL', 'LAUNCH', 'Most taken off that first ride, in rupees. 0 = the whole fare'),
('localride.first_ride_free.text', 'Your first ride is free', 'STRING', 'LAUNCH', 'Shown to the customer on that ride'),
('localride.first_ride_free.text.te', 'మీ మొదటి రైడ్ ఉచితం', 'STRING', 'LAUNCH', 'Shown to the customer on that ride (Telugu; - = use English)'),
('localride.first_ride_free.text.hi', 'आपकी पहली राइड मुफ़्त है', 'STRING', 'LAUNCH', 'Shown to the customer on that ride (Hindi; - = use English)'),
('localride.first_ride_free.driver_text', 'First ride of this customer: free. You get ₹{earn} for it.', 'STRING', 'LAUNCH', 'Shown to the driver before accepting that ride. {earn} = what the driver still gets'),
('localride.first_ride_free.driver_text.te', 'ఈ కస్టమర్‌కు ఇది మొదటి రైడ్, ఉచితం. మీకు ₹{earn} వస్తుంది.', 'STRING', 'LAUNCH', 'Shown to the driver before accepting that ride. {earn} = what the driver still gets (Telugu; - = use English)'),
('localride.first_ride_free.driver_text.hi', 'इस ग्राहक की पहली राइड मुफ़्त है। आपको ₹{earn} मिलेंगे।', 'STRING', 'LAUNCH', 'Shown to the driver before accepting that ride. {earn} = what the driver still gets (Hindi; - = use English)'),
('launch.spots_left', '{left} spots left', 'STRING', 'LAUNCH', 'Counter shown with both offers. {left} = spots still free'),
('launch.spots_left.te', 'ఇంకా {left} స్థానాలు ఉన్నాయి', 'STRING', 'LAUNCH', 'Counter shown with both offers. {left} = spots still free (Telugu; - = use English)'),
('launch.spots_left.hi', '{left} जगहें बाकी हैं', 'STRING', 'LAUNCH', 'Counter shown with both offers. {left} = spots still free (Hindi; - = use English)')
ON CONFLICT (setting_key) DO NOTHING;
