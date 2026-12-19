create table work_item_clarification (
    work_item_id uuid not null references work_item (id),
    position     int  not null,
    stage        text not null,
    question     text not null,
    answer       text not null,
    primary key (work_item_id, position)
);
