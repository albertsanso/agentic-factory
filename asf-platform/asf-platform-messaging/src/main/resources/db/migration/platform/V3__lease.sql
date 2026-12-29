-- Work that one replica at a time should do: who does it, and until when without a renewal.
create table lease (
    name       text        primary key,
    holder     uuid        not null,
    held_until timestamptz not null
);
