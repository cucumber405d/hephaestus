-- Who did what to which order. Written in the transaction of the action itself: no order without its entry, no entry
-- without its order. Not a log: it stays, and it cannot be edited.
create table audit_entry
(
    id       bigint      generated always as identity primary key,
    at       timestamptz not null,
    -- "sub" of the token: a pseudonym, the name behind it is known only to Keycloak
    actor    varchar(64) not null,
    action   varchar(40) not null,
    order_id uuid        not null
);

create index audit_entry_order_idx on audit_entry (order_id);

create function audit_is_append_only() returns trigger language plpgsql as
$$
begin
    raise exception 'audit_entry is append-only';
end;
$$;

create trigger audit_entry_append_only
    before update or delete or truncate on audit_entry
    for each statement execute function audit_is_append_only();
