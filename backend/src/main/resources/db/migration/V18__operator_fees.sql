-- How RideBooking earns from bus operators:
--  1. Commission on tickets sold on RideBooking: system setting bus.commission.percent, or a per-operator rate
--     (bus_operators.commission_percent, set by Super Admin; NULL = the system rate).
--  2. Fee per seat the operator sells outside RideBooking but marks here (portal or Partner API): bus.partner.outside_seat_fee.
--     outside_seat_sales keeps every such sale, so the fee is still known after the seat is released (released = no fee).
--  3. Monthly Partner API fee while the operator has an active API key: bus.partner.monthly_fee (charged per day of the period).
-- All are taken from the operator's settlement (the money customers paid on RideBooking); a negative net means the
-- operator owes RideBooking. Fees start at 0: Super Admin sets them in System Configuration (category BUS).
-- Rollback: DROP TABLE outside_seat_sales; ALTER TABLE bus_operators DROP COLUMN commission_percent;
--           ALTER TABLE operator_settlements DROP COLUMN commission_percent, DROP COLUMN outside_seats,
--             DROP COLUMN outside_seat_fee, DROP COLUMN api_fee;
--           DELETE FROM system_settings WHERE setting_key IN ('bus.partner.outside_seat_fee','bus.partner.monthly_fee');
ALTER TABLE bus_operators ADD COLUMN commission_percent NUMERIC(5,2);
ALTER TABLE operator_settlements ADD COLUMN commission_percent NUMERIC(5,2);
ALTER TABLE operator_settlements ADD COLUMN outside_seats INT NOT NULL DEFAULT 0;
ALTER TABLE operator_settlements ADD COLUMN outside_seat_fee NUMERIC(12,2) NOT NULL DEFAULT 0;
ALTER TABLE operator_settlements ADD COLUMN api_fee NUMERIC(12,2) NOT NULL DEFAULT 0;

CREATE TABLE outside_seat_sales (
    id           BIGSERIAL PRIMARY KEY,
    operator_id  BIGINT       NOT NULL REFERENCES bus_operators(id),
    trip_id      BIGINT       NOT NULL REFERENCES bus_trips(id),
    seat_number  VARCHAR(8)   NOT NULL,
    outside_ref  VARCHAR(60),
    channel      VARCHAR(30)  NOT NULL,
    departure_at TIMESTAMPTZ  NOT NULL,
    held_at      TIMESTAMPTZ  NOT NULL DEFAULT now(),
    released_at  TIMESTAMPTZ
);
CREATE INDEX idx_outside_seat_sales_op ON outside_seat_sales(operator_id, departure_at);
CREATE INDEX idx_outside_seat_sales_open ON outside_seat_sales(trip_id, seat_number) WHERE released_at IS NULL;

INSERT INTO system_settings (setting_key, value, value_type, category, description) VALUES
('bus.partner.outside_seat_fee', '0', 'DECIMAL', 'BUS',
 'Fee (Rs.) for each seat an operator sells outside RideBooking (own website/counter) and marks here; taken from its settlement. Released seats are free.'),
('bus.partner.monthly_fee', '0', 'DECIMAL', 'BUS',
 'Monthly Partner API fee (Rs.) while an operator has an active API key; charged per day in each settlement.')
ON CONFLICT (setting_key) DO NOTHING;
