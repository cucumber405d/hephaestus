-- What every item has is a column; what differs by category lives in attributes
create table item (
    id             uuid           primary key,
    name           varchar(200)   not null,
    description    varchar(2000),
    category       varchar(20)    not null,
    price_amount   numeric(12, 2) not null check (price_amount >= 0),
    price_currency char(3)        not null,
    attributes     jsonb          not null,
    version        bigint         not null check (version > 0),
    -- jsonb itself accepts anything: the attribute each category requires is checked here
    constraint item_required_attribute check (
        case category
            when 'WEAPONS' then coalesce(jsonb_typeof(attributes -> 'bladeLengthCm') = 'number', false)
            when 'ARMOR' then coalesce(jsonb_typeof(attributes -> 'plates') = 'number', false)
            when 'TOOLS' then coalesce(jsonb_typeof(attributes -> 'handleWood') = 'string', false)
            else false
        end)
);

create table price_history (
    item_id  uuid           not null references item (id) on delete cascade,
    amount   numeric(12, 2) not null,
    currency char(3)        not null,
    at       timestamptz    not null,
    -- the item's version with this price: the order of the changes, which a clock cannot promise
    version  bigint         not null,
    primary key (item_id, version)
);

-- Equality on any attribute: attributes @> '{"steel": "C60"}'
create index item_attributes on item using gin (attributes jsonb_path_ops);

-- GIN does not answer "between": every attribute filtered by range needs an index of its own
create index item_blade_length on item (category, ((attributes -> 'bladeLengthCm')::numeric));
create index item_plates on item (category, ((attributes -> 'plates')::numeric));
create index item_weight on item (category, ((attributes -> 'weightKg')::numeric));
create index item_head_weight on item (category, ((attributes -> 'headWeightG')::numeric));
