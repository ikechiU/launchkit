CREATE TABLE workspaces (
    id         UUID PRIMARY KEY,
    name       VARCHAR(80) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE memberships (
    workspace_id UUID        NOT NULL REFERENCES workspaces (id) ON DELETE CASCADE,
    user_id      BIGINT      NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    role         VARCHAR(10) NOT NULL CHECK (role IN ('OWNER', 'ADMIN', 'MEMBER')),
    joined_at    TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (workspace_id, user_id)
);

CREATE INDEX memberships_user_idx ON memberships (user_id);

-- The example feature: something for a workspace to own.
CREATE TABLE projects (
    id           UUID PRIMARY KEY,
    workspace_id UUID         NOT NULL REFERENCES workspaces (id) ON DELETE CASCADE,
    name         VARCHAR(120) NOT NULL,
    created_by   BIGINT       REFERENCES users (id) ON DELETE SET NULL,
    created_at   TIMESTAMPTZ  NOT NULL DEFAULT now()
);

CREATE INDEX projects_workspace_idx ON projects (workspace_id, created_at);

-- Row-level security: Postgres itself hides other workspaces' rows, so a query that forgets its
-- WHERE clause returns nothing instead of someone else's data. The application says who is asking and
-- for which workspace at the start of each transaction (WorkspaceAccess). If it says nothing, no row
-- is visible.
--
-- FORCE makes the rules apply to the tables' owner too, which is the application's own user. They never
-- apply to a superuser, so the application refuses to start as one (SafeDatabaseUser).
CREATE FUNCTION current_workspace() RETURNS UUID LANGUAGE sql STABLE
    AS $$ SELECT NULLIF(current_setting('app.workspace_id', true), '')::uuid $$;

CREATE FUNCTION current_person() RETURNS BIGINT LANGUAGE sql STABLE
    AS $$ SELECT NULLIF(current_setting('app.user_id', true), '')::bigint $$;

ALTER TABLE workspaces ENABLE ROW LEVEL SECURITY;
ALTER TABLE workspaces FORCE ROW LEVEL SECURITY;
ALTER TABLE memberships ENABLE ROW LEVEL SECURITY;
ALTER TABLE memberships FORCE ROW LEVEL SECURITY;
ALTER TABLE projects ENABLE ROW LEVEL SECURITY;
ALTER TABLE projects FORCE ROW LEVEL SECURITY;

CREATE POLICY inside_workspace ON workspaces
    USING (id = current_workspace()) WITH CHECK (id = current_workspace());
CREATE POLICY inside_workspace ON memberships
    USING (workspace_id = current_workspace()) WITH CHECK (workspace_id = current_workspace());
CREATE POLICY inside_workspace ON projects
    USING (workspace_id = current_workspace()) WITH CHECK (workspace_id = current_workspace());

-- Reading only: a person may list the workspaces they belong to, before choosing one.
CREATE POLICY own_memberships ON memberships FOR SELECT
    USING (user_id = current_person());
CREATE POLICY own_workspaces ON workspaces FOR SELECT
    USING (id IN (SELECT m.workspace_id FROM memberships m WHERE m.user_id = current_person()));
