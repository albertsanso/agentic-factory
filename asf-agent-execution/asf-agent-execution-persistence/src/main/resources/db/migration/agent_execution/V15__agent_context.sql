-- How many tokens of repository context a run of the version starts with. 0: none, as for versions published before.
ALTER TABLE agent_execution.agent_version ADD COLUMN context_tokens integer NOT NULL DEFAULT 0;
