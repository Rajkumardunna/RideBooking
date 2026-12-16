-- Bus operators get a base city so a City Admin can approve or reject the operators of their own cities.
-- New sign-ups must choose it. Existing operators take the start city of their first route; operators with no
-- route keep it empty and only an admin of all cities sees them until Super Admin sets the city.
-- Rollback: ALTER TABLE bus_operators DROP COLUMN base_city_id;
ALTER TABLE bus_operators ADD COLUMN base_city_id BIGINT REFERENCES cities(id);

UPDATE bus_operators o
   SET base_city_id = (SELECT r.from_city_id FROM bus_routes r WHERE r.operator_id = o.id ORDER BY r.id LIMIT 1)
 WHERE o.base_city_id IS NULL;

CREATE INDEX idx_bus_operators_base_city ON bus_operators(base_city_id);
