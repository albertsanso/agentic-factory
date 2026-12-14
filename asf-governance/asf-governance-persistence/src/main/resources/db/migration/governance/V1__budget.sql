create table budget (
    work_item_id         uuid    primary key,
    work_item_budget_usd numeric not null,
    run_budget_usd       numeric not null,
    -- The runs for which BudgetExceeded was recorded.
    exceeded_run_ids     uuid[]  not null
);
