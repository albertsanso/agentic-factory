-- The files of audit packs. Rows are only ever inserted, and kept without a time limit.
create table change_delivery.audit_pack_file (
    pack uuid not null,
    name text collate "C" not null,
    project text not null,
    number int not null,
    sha256 text not null,
    content bytea not null,
    primary key (pack, name)
);

create function change_delivery.refuse_change_of_audit_pack() returns trigger language plpgsql as $$
begin
    raise exception 'Files of an audit pack cannot be changed or deleted';
end;
$$;

create trigger audit_pack_file_is_final
    before update or delete on change_delivery.audit_pack_file
    for each row execute function change_delivery.refuse_change_of_audit_pack();

create trigger audit_pack_files_are_kept
    before truncate on change_delivery.audit_pack_file
    for each statement execute function change_delivery.refuse_change_of_audit_pack();
