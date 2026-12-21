-- Whether what an agent does in its sandbox is collected. Versions published before this collect.
ALTER TABLE agent_execution.agent_version ADD COLUMN changes text NOT NULL DEFAULT 'COLLECT';
