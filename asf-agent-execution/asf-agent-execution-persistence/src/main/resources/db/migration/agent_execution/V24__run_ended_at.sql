-- When a run ended, in whatever way. Null while it has not, and for runs that ended before this.
ALTER TABLE agent_execution.run ADD COLUMN ended_at timestamptz;

-- When a running canary was first seen with enough work items to be judged.
ALTER TABLE agent_execution.agent_canary ADD COLUMN ready_at timestamptz;

-- The work that got a version, for the figures of versions and canaries.
CREATE INDEX agent_pin_by_version ON agent_execution.agent_pin (role, version);
