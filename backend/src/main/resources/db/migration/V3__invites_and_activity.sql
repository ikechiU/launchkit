-- An invite is deleted once it is accepted or cancelled; the activity log keeps what happened.
CREATE TABLE invites (
    id           UUID PRIMARY KEY,
    workspace_id UUID         NOT NULL REFERENCES workspaces (id) ON DELETE CASCADE,
    email        VARCHAR(254) NOT NULL CHECK (email = lower(email)),
    role         VARCHAR(10)  NOT NULL CHECK (role IN ('ADMIN', 'MEMBER')),
    token_hash   VARCHAR(64)  NOT NULL UNIQUE,
    invited_by   BIGINT       REFERENCES users (id) ON DELETE SET NULL,
    sent_at      TIMESTAMPTZ  NOT NULL,
    expires_at   TIMESTAMPTZ  NOT NULL,
    UNIQUE (workspace_id, email)
);

-- person_id is who it was done to; subject is a name or an email address; detail is a role.
CREATE TABLE activity (
    id           BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    workspace_id UUID        NOT NULL REFERENCES workspaces (id) ON DELETE CASCADE,
    actor_id     BIGINT      REFERENCES users (id) ON DELETE SET NULL,
    action       VARCHAR(30) NOT NULL,
    person_id    BIGINT      REFERENCES users (id) ON DELETE SET NULL,
    subject      VARCHAR(254),
    detail       VARCHAR(20),
    at           TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX activity_workspace_idx ON activity (workspace_id, id DESC);

-- What would have been emailed, shown inside the application instead.
CREATE TABLE emails (
    id           BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    workspace_id UUID         NOT NULL REFERENCES workspaces (id) ON DELETE CASCADE,
    recipient    VARCHAR(254) NOT NULL,
    subject      VARCHAR(200) NOT NULL,
    body         TEXT         NOT NULL,
    link         TEXT         NOT NULL,
    at           TIMESTAMPTZ  NOT NULL DEFAULT now()
);

CREATE INDEX emails_workspace_idx ON emails (workspace_id, id DESC);

ALTER TABLE invites ENABLE ROW LEVEL SECURITY;
ALTER TABLE invites FORCE ROW LEVEL SECURITY;
ALTER TABLE activity ENABLE ROW LEVEL SECURITY;
ALTER TABLE activity FORCE ROW LEVEL SECURITY;
ALTER TABLE emails ENABLE ROW LEVEL SECURITY;
ALTER TABLE emails FORCE ROW LEVEL SECURITY;

CREATE POLICY inside_workspace ON invites
    USING (workspace_id = current_workspace()) WITH CHECK (workspace_id = current_workspace());
CREATE POLICY inside_workspace ON emails
    USING (workspace_id = current_workspace()) WITH CHECK (workspace_id = current_workspace());

-- Someone holding an invite's link may read that one invite before they belong to the workspace.
CREATE POLICY holds_the_link ON invites FOR SELECT
    USING (token_hash = NULLIF(current_setting('app.invite_token', true), ''));

-- The log can be read and added to. With no policy for UPDATE or DELETE, Postgres refuses both.
CREATE POLICY read_log ON activity FOR SELECT USING (workspace_id = current_workspace());
CREATE POLICY add_to_log ON activity FOR INSERT WITH CHECK (workspace_id = current_workspace());
