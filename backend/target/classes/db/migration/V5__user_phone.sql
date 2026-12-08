-- Mobile number collected on the account request form (10 digits). Nullable: existing accounts have none.
ALTER TABLE users ADD COLUMN phone VARCHAR(10);
