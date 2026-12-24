package de.ibikus.appa.hephaestus.advisor.assistant.adapter.out.handbook;

import de.ibikus.appa.hephaestus.advisor.assistant.application.port.out.SectionIndex;
import de.ibikus.appa.hephaestus.advisor.assistant.domain.Page;
import de.ibikus.appa.hephaestus.advisor.assistant.domain.Section;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/**
 * Vectors and words in one table of PostgreSQL. There is no index on the vectors: about a hundred rows are compared
 * faster one by one, and exactly.
 */
@Repository
class PgSectionIndex implements SectionIndex {

    private static final RowMapper<Section> SECTION =
            (row, number) -> new Section(row.getString("id"), row.getString("title"), row.getString("text"));

    private final JdbcClient jdbc;

    PgSectionIndex(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Map<String, String> pages(String model) {
        return jdbc
                .sql("select distinct page, page_hash from section where model = :model")
                .param("model", model)
                .query((row, number) -> Map.entry(row.getString("page"), row.getString("page_hash")))
                .list()
                .stream()
                .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue, (a, b) -> a));
    }

    @Override
    @Transactional
    public void replace(Page page, String hash, String model, List<float[]> vectors) {
        jdbc.sql("delete from section where page = :page and model = :model")
                .param("page", page.slug())
                .param("model", model)
                .update();
        for (int i = 0; i < page.sections().size(); i++) {
            var section = page.sections().get(i);
            jdbc.sql("""
                            insert into section (id, model, page, page_hash, position, title, text, embedding)
                            values (:id, :model, :page, :hash, :position, :title, :text, :embedding::vector)
                            """)
                    .param("id", section.id())
                    .param("model", model)
                    .param("page", page.slug())
                    .param("hash", hash)
                    .param("position", i)
                    .param("title", section.title())
                    .param("text", section.text())
                    .param("embedding", Arrays.toString(vectors.get(i)))
                    .update();
        }
    }

    @Override
    public void retain(List<String> slugs, String model) {
        jdbc.sql("delete from section where model <> :model or not page = any(:pages::text[])")
                .param("model", model)
                .param("pages", slugs.toArray(String[]::new))
                .update();
    }

    @Override
    public List<Section> nearest(float[] vector, String model, int limit) {
        // materialized: vectors of another model may have another length, and comparing them is an error
        return jdbc.sql("""
                        with own as materialized (select * from section where model = :model)
                        select id, title, text from own order by embedding <=> :vector::vector, id limit :limit
                        """)
                .param("model", model)
                .param("vector", Arrays.toString(vector))
                .param("limit", limit)
                .query(SECTION)
                .list();
    }

    @Override
    public List<Section> matching(String question, String model, int limit) {
        // plainto_tsquery wants every word; a question has many that no section repeats, so & becomes |
        return jdbc.sql("""
                        with query as materialized (
                            select replace(plainto_tsquery('german', :question)::text, '&', '|')::tsquery as q)
                        select id, title, text from section, query
                        where model = :model and words @@ q order by ts_rank(words, q, 1) desc, id limit :limit
                        """)
                .param("question", question)
                .param("model", model)
                .param("limit", limit)
                .query(SECTION)
                .list();
    }
}
