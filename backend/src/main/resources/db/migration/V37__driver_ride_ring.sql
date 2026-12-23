-- Driver ride request ring (23-Dec-2026). The driver app rings like a phone call until the driver accepts or rejects,
-- or the request ends. Super Admin chooses the ringtone in Admin > Driver ringtone: a built-in one, the phone's own,
-- or one uploaded there (file in the shared file storage, see V28). The app gets these values with every request.
-- Undo (only if needed): DROP TABLE ride_ringtones; DELETE FROM system_settings WHERE setting_key LIKE 'localride.ring.%';
CREATE TABLE ride_ringtones (
    id           BIGSERIAL PRIMARY KEY,
    name         VARCHAR(60)  NOT NULL,
    file_name    VARCHAR(60)  NOT NULL UNIQUE,
    size_bytes   INT          NOT NULL,
    created_by   BIGINT       REFERENCES users(id),
    created_at   TIMESTAMPTZ  NOT NULL DEFAULT now()
);
INSERT INTO system_settings (setting_key, value, value_type, category, description) VALUES
('localride.ring.tone', 'OLD_PHONE_BELL', 'STRING', 'LOCALRIDE', 'Ringtone for a new ride request on the driver phone. Choose, listen and upload in Operations > Driver ringtone. OLD_PHONE_BELL, DIGITAL_RING, PHONE (the phone''s own ringtone) or CUSTOM_number (uploaded)'),
('localride.ring.volume', 'ALARM', 'STRING', 'LOCALRIDE', 'ALARM = rings with the alarm volume, also when the phone is on silent. RING = rings with the ringtone volume (no sound on silent)'),
('localride.ring.vibrate', 'true', 'BOOLEAN', 'LOCALRIDE', 'Vibrate while a new ride request rings'),
('localride.ring.full_screen', 'true', 'BOOLEAN', 'LOCALRIDE', 'Show a new ride request on the locked screen like an incoming call'),
('localride.ring.upload_max_mb', '2', 'INT', 'LOCALRIDE', 'Largest ringtone file Super Admin can upload, in MB (1 to 10)');
