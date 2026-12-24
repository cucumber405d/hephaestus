-- The connector's database user. V2__cdc.sql grants it the table item and nothing else.
create role cdc login replication password 'cdc';
