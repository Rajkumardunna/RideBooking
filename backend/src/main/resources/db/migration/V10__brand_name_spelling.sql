-- Brand name spelling: "RideBokking" -> "RideBooking" in texts stored in the database
-- (branding setting, SMS/notification templates, published translations, chatbot answers).
-- Only the visible text changes; keys, codes, package names and URLs stay as they are.
-- A value an admin already changed to something else is left alone (replace() only touches the old spelling).
-- Rollback: run the same UPDATEs with the two spellings swapped.
UPDATE system_settings        SET value = replace(value, 'RideBokking', 'RideBooking') WHERE value LIKE '%RideBokking%';
UPDATE notification_templates SET title = replace(title, 'RideBokking', 'RideBooking'),
                                  body  = replace(body,  'RideBokking', 'RideBooking')
                              WHERE title LIKE '%RideBokking%' OR body LIKE '%RideBokking%';
UPDATE translations           SET value = replace(value, 'RideBokking', 'RideBooking') WHERE value LIKE '%RideBokking%';
UPDATE chatbot_intents        SET answer = replace(answer, 'RideBokking', 'RideBooking'),
                                  keywords = replace(keywords, 'RideBokking', 'RideBooking')
                              WHERE answer LIKE '%RideBokking%' OR keywords LIKE '%RideBokking%';
