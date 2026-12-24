package de.ibikus.appa.hephaestus.polyglot.catalog.adapter.out.jsonb;

import de.ibikus.appa.hephaestus.polyglot.catalog.application.port.out.TextSearch;
import de.ibikus.appa.hephaestus.polyglot.catalog.domain.Category;
import de.ibikus.appa.hephaestus.polyglot.catalog.domain.SearchQuery;
import de.ibikus.appa.hephaestus.polyglot.catalog.domain.SearchResult;
import java.sql.Types;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import tools.jackson.databind.json.JsonMapper;

/** Full text search and trigrams of PostgreSQL behind the same answer as the search service gives. */
@Repository
@ConditionalOnProperty(name = "catalog.store", havingValue = "postgres")
class PostgresTextSearch implements TextSearch {

    /**
     * One statement for hits, total and facets: the matching rows are found and ranked once. An item matches by its
     * words in any form (@@), or because a part of its name looks like the text (&lt;%, see the threshold in
     * application.yaml): that covers typos and the second half of compounds. Names of equal score are told apart by the
     * letters that differ, counted only for those that could still be among the best. The words are materialized: from
     * the sixth execution PostgreSQL plans without the parameters and would parse the text again for every row.
     */
    private static final String SEARCH = """
            with query as materialized (
                select websearch_to_tsquery('german', :text) as words
            ), found as materialized (
                select id, name, category, ts_rank(search, words) + word_similarity(:text, name) as score
                from item, query
                where search @@ words or cast(:text as text) <% name
            ), wanted as (
                select * from found where cast(:category as text) is null or category = :category
            ), best as (
                select id, name, category, score, (
                    select min(levenshtein(lower(left(:text, 100)), lower(left(word, 100))))
                    from string_to_table(name, ' ') as word) as typos
                from (select * from wanted order by score desc fetch first (:limit) rows with ties) as candidates
                order by score desc, typos, id
                limit :limit
            )
            select
                (select count(*) from wanted) as total,
                (select coalesce(jsonb_object_agg(category, n), '{}')
                 from (select category, count(*) as n from found group by category) as counted) as facets,
                (select coalesce(jsonb_agg(to_jsonb(best) order by score desc, typos, id), '[]') from best) as items""";

    private final JdbcClient jdbc;
    private final JsonMapper json;

    PostgresTextSearch(JdbcClient jdbc, JsonMapper json) {
        this.jdbc = jdbc;
        this.json = json;
    }

    @Override
    public SearchResult search(SearchQuery query) {
        return jdbc.sql(SEARCH)
                .param("text", query.text())
                .param(
                        "category",
                        query.category() == null ? null : query.category().name(),
                        Types.VARCHAR)
                .param("limit", query.limit())
                .query((rs, row) -> {
                    var facets = new EnumMap<Category, Long>(Category.class);
                    json.readTree(rs.getString("facets"))
                            .properties()
                            .forEach(facet -> facets.put(
                                    Category.valueOf(facet.getKey()),
                                    facet.getValue().asLong()));
                    var items = new ArrayList<SearchResult.Hit>();
                    for (var hit : json.readTree(rs.getString("items"))) {
                        items.add(new SearchResult.Hit(
                                UUID.fromString(hit.path("id").asString()),
                                hit.path("name").asString(),
                                Category.valueOf(hit.path("category").asString()),
                                hit.path("score").asDouble()));
                    }
                    return new SearchResult(rs.getLong("total"), facets, items);
                })
                .single();
    }
}
