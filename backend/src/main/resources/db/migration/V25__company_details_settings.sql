-- Business details shown on the customer website's About, Contact, Terms, Privacy and Refund pages and in the footer.
-- Empty = the website shows a clear "to be added" placeholder. Payment gateways (Razorpay etc.) check these pages.
-- Rollback: DELETE FROM system_settings WHERE setting_key IN ('company.legal_name','company.address','support.email',
--           'support.hours','company.refund_days','company.grievance_officer');
INSERT INTO system_settings (setting_key, value, value_type, category, description) VALUES
('company.legal_name', '', 'STRING', 'COMPANY', 'Registered business / legal name shown on website policy pages and footer'),
('company.address', '', 'STRING', 'COMPANY', 'Registered business address shown on Contact us and policy pages'),
('support.email', '', 'STRING', 'SUPPORT', 'Customer support email shown on Contact us and policy pages'),
('support.hours', '', 'STRING', 'SUPPORT', 'Support hours, e.g. "9 AM to 9 PM, all days"'),
('company.refund_days', '5-7', 'STRING', 'COMPANY', 'Working days for a refund to reach the customer, shown on the refund policy'),
('company.grievance_officer', '', 'STRING', 'COMPANY', 'Grievance officer name for the Privacy Policy (IT Rules, India)')
ON CONFLICT (setting_key) DO NOTHING;
