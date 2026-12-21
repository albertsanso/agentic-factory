-- The total line coverage of a base commit, measured once per repository, commit and command.
create table coverage_baseline (
    repository text   not null,
    commit_id  text   not null,
    command    text   not null,
    covered    bigint not null,
    total      bigint not null,
    primary key (repository, commit_id, command)
);
