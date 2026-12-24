-- One PostgreSQL to save memory, but two databases and two owners: neither service can read the other's tables
create user advisor password 'advisor';
create user workshop password 'workshop';
create database advisor owner advisor;
create database workshop owner workshop;
revoke connect on database advisor from public;
revoke connect on database workshop from public;
\connect advisor
-- takes a superuser; the service's own migration finds it in place
create extension vector;
