-- A run of an agent evaluation, without a work item: it ends with TrialEnded in place of the events of a run.
ALTER TABLE agent_execution.run ADD COLUMN trial boolean NOT NULL DEFAULT false;
