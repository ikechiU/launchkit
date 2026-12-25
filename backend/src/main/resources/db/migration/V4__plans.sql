-- What each plan allows is in the code (Plan.java).
ALTER TABLE workspaces ADD COLUMN plan VARCHAR(10) NOT NULL DEFAULT 'FREE' CHECK (plan IN ('FREE', 'PRO', 'BUSINESS'));
