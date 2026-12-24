-- The risk classes of projects that a version defines, with the examples for them, as JSON. Null for a version without
-- any, and in a column of its own, so that the previous release still reads every version.
alter table policy_version add column risk_classes text;

-- The class of the project when the change was assessed. Null if it had none.
alter table risk_assessment add column risk_class text;
