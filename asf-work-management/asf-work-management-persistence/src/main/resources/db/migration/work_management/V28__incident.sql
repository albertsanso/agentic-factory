-- The deployed commit of the incident that a work item analyses; null for other work.
alter table work_item add column incident_commit text;
