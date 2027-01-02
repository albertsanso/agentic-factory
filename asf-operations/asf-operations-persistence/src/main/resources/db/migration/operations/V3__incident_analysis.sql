-- What is known of an incident beside its alerts, and the work item that analyses it.
alter table operations.incident add column analysis jsonb not null default
    '{"signals": [], "deployments": [], "note": null, "workItem": null, "run": null, "report": null}';
alter table operations.incident add column work_item_id uuid;
create index incident_of_work_item on operations.incident (work_item_id);
