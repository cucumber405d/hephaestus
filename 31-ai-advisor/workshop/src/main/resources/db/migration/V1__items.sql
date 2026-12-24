create table item (
    id          varchar(10) primary key,
    name        varchar(100)   not null,
    category    varchar(10)    not null check (category in ('WEAPONS', 'ARMOR', 'TOOLS')),
    description varchar(500)   not null,
    price       numeric(10, 2) not null check (price > 0),
    stock       integer        not null check (stock >= 0)
);

-- One row for each confirmed change: the primary key turns a repeated request into a no-op
create table basket_change (
    change_id uuid primary key,
    basket_id uuid        not null,
    item_id   varchar(10) not null references item,
    quantity  integer     not null check (quantity between 1 and 99),
    at        timestamptz not null default now()
);
create index basket_change_basket on basket_change (basket_id);
