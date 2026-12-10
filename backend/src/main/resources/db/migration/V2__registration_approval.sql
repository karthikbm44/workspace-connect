-- Self-registered accounts stay pending (and inactive) until an administrator approves them.
ALTER TABLE users ADD COLUMN pending BOOLEAN NOT NULL DEFAULT FALSE;
