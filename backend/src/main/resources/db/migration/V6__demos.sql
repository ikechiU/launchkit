-- One visitor's private demo: its people and workspaces go when it does.
CREATE TABLE demos (
    id         UUID PRIMARY KEY,
    expires_at TIMESTAMPTZ NOT NULL
);

CREATE INDEX demos_expires_idx ON demos (expires_at);

ALTER TABLE users ADD COLUMN demo_id UUID REFERENCES demos (id) ON DELETE CASCADE;
-- What the person starts as, for the switcher. What they may do is in memberships, as for everyone.
ALTER TABLE users ADD COLUMN demo_role VARCHAR(10) CHECK (demo_role IN ('OWNER', 'ADMIN', 'MEMBER'));
CREATE INDEX users_demo_idx ON users (demo_id) WHERE demo_id IS NOT NULL;

-- No cascade: a workspace may have a subscription at Stripe that must be ended first.
ALTER TABLE workspaces ADD COLUMN demo_id UUID REFERENCES demos (id);
CREATE INDEX workspaces_demo_idx ON workspaces (demo_id) WHERE demo_id IS NOT NULL;

-- The clean-up may list the workspaces of the demo it is deleting.
CREATE POLICY of_a_demo ON workspaces FOR SELECT
    USING (demo_id = NULLIF(current_setting('app.demo_id', true), '')::uuid);
