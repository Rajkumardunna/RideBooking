-- Admin ON/OFF switch for Razorpay online payments (Super Admin > System Configuration > PAYMENT).
-- OFF (default): customers see only cash, even when Razorpay keys are set. ON: Razorpay is offered when its keys are set.
-- The keys themselves stay only in the server environment (RB_RAZORPAY_KEY_ID / RB_RAZORPAY_KEY_SECRET /
-- RB_RAZORPAY_WEBHOOK_SECRET); they are never stored here.
-- Rollback: DELETE FROM system_settings WHERE setting_key = 'payment.razorpay.enabled';
INSERT INTO system_settings (setting_key, value, value_type, category, description) VALUES
('payment.razorpay.enabled', 'false', 'BOOLEAN', 'PAYMENT',
 'Razorpay online payment ON/OFF. true = customers can pay online (needs Razorpay keys on the server). false = cash only')
ON CONFLICT (setting_key) DO NOTHING;
