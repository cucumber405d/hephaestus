-- Search with what PostgreSQL ships itself: full text for words and their forms, pg_trgm for typos and parts of words
create extension if not exists pg_trgm;
-- levenshtein() decides between names that share the same trigrams with a mistyped word
create extension if not exists fuzzystrmatch;

-- The name weighs more than the description. 'german' knows the forms (Dolche -> dolch) and the stop words, but it does
-- not split compounds: "Hammer" is not a word of "Schmiedehammer". That part is the trigrams' job.
alter table item add column search tsvector generated always as (
    setweight(to_tsvector('german', name), 'A') || setweight(to_tsvector('german', coalesce(description, '')), 'B')
) stored;

create index item_search on item using gin (search);
create index item_name_trigrams on item using gin (name gin_trgm_ops);
