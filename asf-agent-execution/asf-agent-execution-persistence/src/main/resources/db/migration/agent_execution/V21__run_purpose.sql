-- What a run is for: WORK, TRIAL or PROPOSAL. Null for runs from before and for those that the previous release inserts,
-- where the column "trial" says it, which stays for that release.
ALTER TABLE agent_execution.run ADD COLUMN purpose text;
