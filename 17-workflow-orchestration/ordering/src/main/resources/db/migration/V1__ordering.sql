-- An order: the saga's state lives in Temporal; this row is what the API shows (written by the workflow's
-- activity "OrderingRecord")
create table purchase_order
(
    id              uuid           primary key,
    customer_id     varchar(64)    not null,
    status          varchar(20)    not null,
    amount          numeric(12, 2) not null,
    reason          varchar(200),
    -- client key of POST /api/orders: the same key, the same order
    idempotency_key varchar(100)   unique,
    -- set once by POST /cancel: a second cancel is a conflict
    cancel_requested_at timestamptz,
    created_at      timestamptz    not null,
    updated_at      timestamptz    not null
);

create table order_line
(
    order_id uuid        not null references purchase_order (id),
    sku      varchar(40) not null,
    quantity int         not null,
    primary key (order_id, sku)
);

-- What happened, in order
create table order_history
(
    id       bigserial    primary key,
    order_id uuid         not null references purchase_order (id),
    at       timestamptz  not null,
    entry    varchar(200) not null
);

-- Daily digest (Temporal schedule "orders-digest"): orders waiting for the receipt longer than a threshold
create table digest
(
    id      bigserial   primary key,
    at      timestamptz not null,
    waiting int         not null
);
