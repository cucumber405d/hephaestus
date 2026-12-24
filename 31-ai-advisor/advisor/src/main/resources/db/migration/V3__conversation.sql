create table conversation (
    id            uuid primary key,
    summary       text   not null default '',
    -- the summary covers the messages up to this one
    summarised_to bigint not null default 0
);

create table message (
    number          bigint generated always as identity primary key,
    conversation_id uuid        not null references conversation,
    role            varchar(10) not null check (role in ('CUSTOMER', 'ASSISTANT')),
    text            text        not null
);
create index message_conversation on message (conversation_id, number);

-- One row per question: rows are added and never changed, so parallel questions cannot lose each other's tokens
create table token_usage (
    at              timestamptz not null,
    conversation_id uuid        not null,
    tokens          integer     not null
);
create index token_usage_conversation on token_usage (conversation_id);
create index token_usage_at on token_usage (at);

create table answer (
    id              uuid primary key,
    at              timestamptz  not null,
    conversation_id uuid         not null,
    question        text         not null,
    text            text         not null,
    sources         text[]       not null,
    items           text[]       not null,
    refused         boolean      not null,
    model           varchar(100) not null
);

create table feedback (
    answer_id uuid primary key references answer,
    helpful   boolean not null,
    comment   text
);
