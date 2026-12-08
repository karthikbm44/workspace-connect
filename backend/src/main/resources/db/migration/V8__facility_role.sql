-- A FACILITY account only shows the rotating QR code on the screen in the work zone.
ALTER TABLE users DROP CONSTRAINT ck_users_role;
ALTER TABLE users ADD CONSTRAINT ck_users_role CHECK (role IN ('EMPLOYEE', 'MANAGER', 'ADMIN', 'FACILITY'));
