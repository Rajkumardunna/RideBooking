-- Fixes from the real phone test (28-Dec-2026). Super Admin changes all of these in Admin > Settings.
-- Undo (only if needed): DELETE FROM system_settings WHERE setting_key IN
--   ('bus.amenity.labels', 'bus.trip.complete_after_minutes', 'maps.route.enabled', 'maps.route.url');
INSERT INTO system_settings (setting_key, value, value_type, category, description) VALUES
('bus.amenity.labels', 'WIFI=Wi-Fi, CHARGING=Charging point, WATER=Water bottle, BLANKET=Blanket, READING_LIGHT=Reading light, AC=AC, TOILET=Toilet, ENTERTAINMENT=Entertainment, GPS=GPS tracking', 'STRING', 'BUS', 'Names of bus facilities shown to customers and operators, as CODE=Name separated by commas. A code left out uses its normal name.'),
('bus.trip.complete_after_minutes', '60', 'INT', 'BUS', 'A bus trip shows as Completed this many minutes after its expected arrival, even if the operator did not press Arrived (0 to 2880)'),
('maps.route.enabled', 'true', 'BOOLEAN', 'MAPS', 'Draw the LocalRide route along the roads. Off = straight line. Fares do not change.'),
('maps.route.url', 'https://routing.openstreetmap.de/routed-car', 'STRING', 'MAPS', 'OSRM route server (https). The default is a free public server for light use only; use your own OSRM server before going public.')
ON CONFLICT (setting_key) DO NOTHING;
