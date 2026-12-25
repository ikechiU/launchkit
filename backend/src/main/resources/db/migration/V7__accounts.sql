-- A made-up person in a demo may have any address without taking it from its real owner.
ALTER TABLE users DROP CONSTRAINT users_email_key;
CREATE UNIQUE INDEX users_email_idx ON users (email) WHERE demo_id IS NULL;
CREATE UNIQUE INDEX users_demo_email_idx ON users (demo_id, email) WHERE demo_id IS NOT NULL;

-- Accounts nobody uses are deleted, after a warning.
ALTER TABLE users ADD COLUMN last_seen_at TIMESTAMPTZ NOT NULL DEFAULT now();
ALTER TABLE users ADD COLUMN warned_at TIMESTAMPTZ;
CREATE INDEX users_last_seen_idx ON users (last_seen_at) WHERE demo_id IS NULL;

-- Links that prove someone reads an address. A new one replaces the last; using one deletes it.
CREATE TABLE email_links (
    kind       VARCHAR(10)  NOT NULL CHECK (kind IN ('SIGN_UP', 'RESET')),
    email      VARCHAR(254) NOT NULL,
    token_hash VARCHAR(64)  NOT NULL UNIQUE,
    expires_at TIMESTAMPTZ  NOT NULL,
    PRIMARY KEY (kind, email)
);

-- One row for each email sent, kept for a day to count them. Addresses are hashed.
CREATE TABLE sent_emails (
    id        BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    recipient VARCHAR(64) NOT NULL,
    sender_id BIGINT REFERENCES users (id) ON DELETE SET NULL,
    at        TIMESTAMPTZ NOT NULL
);

CREATE INDEX sent_emails_at_idx ON sent_emails (at);
CREATE INDEX sent_emails_sender_idx ON sent_emails (sender_id);
