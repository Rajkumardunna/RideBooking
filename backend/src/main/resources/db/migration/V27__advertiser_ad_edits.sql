-- Advertisers can edit their own ad. The first edit of an approved ad goes live straight away;
-- later edits wait in the pending_* columns until Super Admin approves them (the old ad keeps showing).
-- Undo (only if needed): ALTER TABLE advertiser_ads DROP COLUMN edit_count, DROP COLUMN edit_status, DROP COLUMN edit_reject_reason,
--   DROP COLUMN edit_requested_at, DROP COLUMN pending_title, DROP COLUMN pending_subtitle, DROP COLUMN pending_image_url,
--   DROP COLUMN pending_link_type, DROP COLUMN pending_link_value, DROP COLUMN pending_city_id, DROP COLUMN pending_start_date;
ALTER TABLE advertiser_ads ADD COLUMN edit_count INT NOT NULL DEFAULT 0;
ALTER TABLE advertiser_ads ADD COLUMN edit_status VARCHAR(20);
ALTER TABLE advertiser_ads ADD COLUMN edit_reject_reason VARCHAR(200);
ALTER TABLE advertiser_ads ADD COLUMN edit_requested_at TIMESTAMPTZ;
ALTER TABLE advertiser_ads ADD COLUMN pending_title VARCHAR(120);
ALTER TABLE advertiser_ads ADD COLUMN pending_subtitle VARCHAR(160);
ALTER TABLE advertiser_ads ADD COLUMN pending_image_url VARCHAR(500);
ALTER TABLE advertiser_ads ADD COLUMN pending_link_type VARCHAR(20);
ALTER TABLE advertiser_ads ADD COLUMN pending_link_value VARCHAR(500);
ALTER TABLE advertiser_ads ADD COLUMN pending_city_id BIGINT;
ALTER TABLE advertiser_ads ADD COLUMN pending_start_date DATE;
