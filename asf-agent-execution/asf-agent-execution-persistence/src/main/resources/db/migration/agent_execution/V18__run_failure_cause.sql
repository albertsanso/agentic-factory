-- Whose failure a failed run is, AGENT or FACTORY. Null for runs that failed before this existed, which count as
-- FACTORY.
ALTER TABLE agent_execution.run ADD COLUMN failure_cause text;
