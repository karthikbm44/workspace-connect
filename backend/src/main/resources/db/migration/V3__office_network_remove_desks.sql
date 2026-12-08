-- Desk reservations are no longer part of the product.
DROP TABLE desk_reservations;
DROP TABLE desks;

-- Whether the check-in request came from the configured office network.
-- NULL = not configured / not checked. Only the yes/no result is stored, never the IP address.
ALTER TABLE attendance_sessions ADD COLUMN on_office_network BOOLEAN;
