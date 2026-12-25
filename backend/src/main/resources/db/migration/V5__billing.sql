-- What Stripe last told us about a workspace's subscription. Stripe holds the truth; this is a copy.
CREATE TABLE billing (
    workspace_id    UUID         PRIMARY KEY REFERENCES workspaces (id) ON DELETE CASCADE,
    customer_id     VARCHAR(255) NOT NULL UNIQUE,
    subscription_id VARCHAR(255),
    renews_at       TIMESTAMPTZ,
    ending          BOOLEAN      NOT NULL DEFAULT false,
    past_due        BOOLEAN      NOT NULL DEFAULT false,
    checkout_id     VARCHAR(255),
    checkout_by     BIGINT       REFERENCES users (id) ON DELETE SET NULL
);

ALTER TABLE billing ENABLE ROW LEVEL SECURITY;
ALTER TABLE billing FORCE ROW LEVEL SECURITY;

CREATE POLICY inside_workspace ON billing
    USING (workspace_id = current_workspace()) WITH CHECK (workspace_id = current_workspace());

-- A message signed by Stripe names a customer, not a workspace. It may read that one row to find out which.
CREATE POLICY named_by_stripe ON billing FOR SELECT
    USING (customer_id = NULLIF(current_setting('app.stripe_customer', true), ''));
