ALTER TABLE installations ADD COLUMN request_push_since INTEGER;

CREATE TABLE trusted_contact_request_deliveries (
  request_id TEXT NOT NULL,
  requested_at INTEGER NOT NULL,
  installation_id TEXT NOT NULL,
  lease_until INTEGER NOT NULL,
  finished INTEGER NOT NULL DEFAULT 0,
  PRIMARY KEY (request_id, requested_at, installation_id)
);

CREATE INDEX trusted_contact_request_deliveries_requested_at
ON trusted_contact_request_deliveries(requested_at);
