-- Debezium reads this table from the WAL. It uses the publication and does not create one: which tables leave the
-- service is decided here, next to their schema. The price history stays inside.
create publication cdc_items for table item;

-- The connector's database user comes from outside (connect/cdc-role.sql); without CDC there is none, as in the tests
do $$
begin
    if exists (select from pg_roles where rolname = '${cdcUser}') then
        grant select on item to ${cdcUser};
    end if;
end
$$;
