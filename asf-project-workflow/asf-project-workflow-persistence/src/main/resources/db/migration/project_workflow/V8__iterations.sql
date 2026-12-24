-- What a definition says about iterations; all null for one that says nothing, as every version from before.
alter table workflow_definition add column iterations_required boolean;
alter table workflow_definition add column scope_approvers text[];
alter table workflow_definition add column change_approvers text[];

-- How a project plans its iterations; all null for continuous flow, as every project from before and what the previous
-- release sets up. The cost of a work item is null for its budget.
alter table project add column iteration_weeks integer;
alter table project add column iteration_review_hours numeric;
alter table project add column iteration_agent_budget_usd numeric;
alter table project add column review_minutes_per_work_item integer;
alter table project add column cost_per_work_item_usd numeric;
