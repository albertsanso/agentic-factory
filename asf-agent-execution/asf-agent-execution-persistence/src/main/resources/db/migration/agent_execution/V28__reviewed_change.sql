-- A change that the factory merged and a person reviewed, one for each work item: the role and version of the stage
-- to which defects return, and whether the review found one.
create table reviewed_change (
    work_item_id uuid        primary key,
    role         text        not null,
    version      text        not null,
    defect       boolean     not null,
    reviewed_at  timestamptz not null
);

create index reviewed_change_of_version on reviewed_change (role, version);
