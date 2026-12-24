-- In the stack an init script has created the extension: that takes a superuser, and the service is none
create extension if not exists vector;

create table section (
    id        varchar(120) not null,
    -- the embedding model: its name is part of the key, vectors of two models cannot be compared
    model     varchar(100) not null,
    page      varchar(60)  not null,
    page_hash char(64)     not null,
    position  integer      not null,
    title     varchar(200) not null,
    text      text         not null,
    -- without a length: it depends on the model
    embedding vector       not null,
    words     tsvector generated always as
        (setweight(to_tsvector('german', title), 'A') || setweight(to_tsvector('german', text), 'B')) stored,
    primary key (id, model)
);
