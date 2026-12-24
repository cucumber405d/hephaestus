-- What the assistant has proposed and a person has to confirm
create table proposal (
    id              uuid primary key,
    conversation_id uuid           not null,
    item_id         varchar(10)    not null,
    name            varchar(100)   not null,
    quantity        integer        not null check (quantity between 1 and 99),
    price           numeric(10, 2) not null,
    expires_at      timestamptz    not null,
    state           varchar(10)    not null check (state in ('OPEN', 'SENT', 'CONFIRMED'))
);
