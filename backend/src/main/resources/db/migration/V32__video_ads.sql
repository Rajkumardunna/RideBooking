-- Video ads (21-Dec-2026): a banner / advertiser ad can have a short video (uploaded MP4 or a YouTube link) on top of
-- its photo. The photo stays required: it is the cover shown until the video loads, and when videos are switched off.
-- Rollback: ALTER TABLE home_banners DROP COLUMN video_url;
--           ALTER TABLE advertiser_ads DROP COLUMN video_url, DROP COLUMN pending_video_url;
--           ALTER TABLE ad_plans DROP COLUMN video_allowed;
--           DELETE FROM system_settings WHERE setting_key LIKE 'ads.video_%';
ALTER TABLE home_banners   ADD COLUMN video_url         VARCHAR(500);
ALTER TABLE advertiser_ads ADD COLUMN video_url         VARCHAR(500);
ALTER TABLE advertiser_ads ADD COLUMN pending_video_url VARCHAR(500);
ALTER TABLE ad_plans       ADD COLUMN video_allowed     BOOLEAN NOT NULL DEFAULT TRUE;

INSERT INTO system_settings (setting_key, value, value_type, category, description) VALUES
('ads.video_enabled', 'true', 'BOOLEAN', 'ADS', 'Video ads. false = every ad shows only its photo (no video is played anywhere).'),
('ads.video_upload_enabled', 'true', 'BOOLEAN', 'ADS', 'Uploaded video files (MP4). false = no new uploads and uploaded videos are not played (saves server data); YouTube links still play.'),
('ads.video_youtube_enabled', 'true', 'BOOLEAN', 'ADS', 'YouTube video links. false = YouTube videos are not accepted or played.'),
('ads.video_max_mb', '2', 'INT', 'ADS', 'Largest uploaded video in MB (1 to 20). Every view downloads it once, so small is cheaper.'),
('ads.video_max_seconds', '15', 'INT', 'ADS', 'Longest uploaded video in seconds (3 to 120).');
