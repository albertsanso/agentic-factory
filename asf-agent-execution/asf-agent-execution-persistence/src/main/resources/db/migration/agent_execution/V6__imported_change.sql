-- What the branch of a pull request held when feedback sent the work back. The newest of these and of the changes
-- of finished runs is where the next run starts.
create table imported_change (
    import_id    uuid        primary key,
    work_item_id uuid        not null,
    base_commit  text        not null,
    patch        text        not null,
    three_way    boolean     not null,
    imported_at  timestamptz not null default clock_timestamp()
);

create index imported_change_by_work_item on imported_change (work_item_id, imported_at);
