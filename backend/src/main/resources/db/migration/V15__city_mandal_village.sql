-- Cities can also record the mandal (sub-district / tehsil / taluk) and village, picked in the admin portal from
-- the official Local Government Directory lists after the district. Both are optional; existing cities keep working.
-- Rollback: ALTER TABLE cities DROP COLUMN village, DROP COLUMN sub_district;
ALTER TABLE cities ADD COLUMN sub_district VARCHAR(80);
ALTER TABLE cities ADD COLUMN village VARCHAR(120);
