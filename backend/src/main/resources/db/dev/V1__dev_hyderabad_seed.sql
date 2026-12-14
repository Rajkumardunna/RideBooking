-- DEV-only reference data. This location is loaded only by application-dev.yml.
INSERT INTO cities (name, state, code, latitude, longitude, default_language, popular, local_ride_enabled)
SELECT 'Hyderabad', 'Telangana', 'HYD', 17.385044, 78.486671, 'te', TRUE, TRUE
WHERE NOT EXISTS (SELECT 1 FROM cities WHERE code = 'HYD');

INSERT INTO service_areas (city_id, name, center_lat, center_lng, radius_km)
SELECT id, 'Hyderabad core', 17.400000, 78.470000, 25
FROM cities c
WHERE c.code = 'HYD'
  AND NOT EXISTS (
    SELECT 1 FROM service_areas sa
    WHERE sa.city_id = c.id AND sa.name = 'Hyderabad core'
  );
