-- Set when the employee scanned the rotating code shown in the work zone. NULL = not verified in the zone.
ALTER TABLE attendance_sessions ADD COLUMN zone_verified_at TIMESTAMP WITH TIME ZONE;
