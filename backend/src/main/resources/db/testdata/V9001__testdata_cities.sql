-- TESTING ENVIRONMENT ONLY (this folder is not loaded by the production profile).
INSERT INTO cities (name, state, code, latitude, longitude, default_language, popular, local_ride_enabled) VALUES
('Hyderabad',     'Telangana',      'HYD', 17.385044, 78.486671, 'te', TRUE,  TRUE),
('Vijayawada',    'Andhra Pradesh', 'VJA', 16.506174, 80.648015, 'te', TRUE,  TRUE),
('Visakhapatnam', 'Andhra Pradesh', 'VSKP', 17.686816, 83.218482, 'te', TRUE, FALSE),
('Bengaluru',     'Karnataka',      'BLR', 12.971599, 77.594566, 'en', TRUE,  FALSE),
('Chennai',       'Tamil Nadu',     'MAA', 13.082680, 80.270718, 'en', TRUE,  FALSE),
('Tirupati',      'Andhra Pradesh', 'TPTY', 13.628756, 79.419179, 'te', FALSE, FALSE),
('Warangal',      'Telangana',      'WGL', 17.968901, 79.594054, 'te', FALSE, FALSE),
('Guntur',        'Andhra Pradesh', 'GNT', 16.306652, 80.436540, 'te', FALSE, FALSE),
('Nellore',       'Andhra Pradesh', 'NLR', 14.442599, 79.986456, 'te', FALSE, FALSE),
('Delhi',         'Delhi',          'DEL', 28.613939, 77.209023, 'hi', TRUE,  FALSE);

INSERT INTO service_areas (city_id, name, center_lat, center_lng, radius_km)
SELECT id, 'Hyderabad core', 17.400000, 78.470000, 25 FROM cities WHERE code = 'HYD';
INSERT INTO service_areas (city_id, name, center_lat, center_lng, radius_km)
SELECT id, 'Vijayawada city', 16.506174, 80.648015, 12 FROM cities WHERE code = 'VJA';
