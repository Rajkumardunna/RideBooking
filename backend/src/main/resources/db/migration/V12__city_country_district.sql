-- Cities get a country and a district so the admin portal can pick Country > State > District > City from lists
-- instead of free text. Existing cities keep working: country defaults to India, district stays empty until an admin
-- edits the city. The two known DEV/pilot cities are filled in here.
-- Rollback: ALTER TABLE cities DROP COLUMN district, DROP COLUMN country;
ALTER TABLE cities ADD COLUMN country VARCHAR(80) NOT NULL DEFAULT 'India';
ALTER TABLE cities ADD COLUMN district VARCHAR(80);

UPDATE cities SET district = 'Hyderabad'
 WHERE district IS NULL AND lower(name) = 'hyderabad' AND lower(state) = 'telangana';
UPDATE cities SET district = 'NTR'
 WHERE district IS NULL AND lower(name) = 'vijayawada' AND lower(state) = 'andhra pradesh';
