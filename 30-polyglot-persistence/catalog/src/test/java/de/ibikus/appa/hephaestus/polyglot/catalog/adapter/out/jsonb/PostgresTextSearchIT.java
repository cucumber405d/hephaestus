package de.ibikus.appa.hephaestus.polyglot.catalog.adapter.out.jsonb;

import static org.assertj.core.api.Assertions.assertThat;

import de.ibikus.appa.hephaestus.polyglot.catalog.DuelSample;
import de.ibikus.appa.hephaestus.polyglot.catalog.PostgresTestcontainers;
import de.ibikus.appa.hephaestus.polyglot.catalog.application.port.out.CardStore;
import de.ibikus.appa.hephaestus.polyglot.catalog.application.port.out.TextSearch;
import de.ibikus.appa.hephaestus.polyglot.catalog.domain.Attributes;
import de.ibikus.appa.hephaestus.polyglot.catalog.domain.Category;
import de.ibikus.appa.hephaestus.polyglot.catalog.domain.Item;
import de.ibikus.appa.hephaestus.polyglot.catalog.domain.ItemId;
import de.ibikus.appa.hephaestus.polyglot.catalog.domain.Money;
import de.ibikus.appa.hephaestus.polyglot.catalog.domain.SearchQuery;
import de.ibikus.appa.hephaestus.polyglot.catalog.domain.SearchResult;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import tools.jackson.databind.JsonNode;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
@Import(PostgresTestcontainers.class)
class PostgresTextSearchIT {

    @Autowired
    TextSearch search;

    @Autowired
    CardStore store;

    @Autowired
    JdbcClient jdbc;

    @BeforeEach
    void empty() {
        jdbc.sql("delete from item").update();
    }

    /** No winner is fixed here: the test shows what this side can do and fails only if the plain word is not found. */
    @Test
    void answersTheLabelledQueries() throws Exception {
        DuelSample.items().forEach(item -> store.create(item(item), Instant.EPOCH));

        var verdicts = DuelSample.judge((text, category) -> ids(find(text, category)));

        verdicts.forEach((query, ok) -> System.out.println("PostgreSQL  " + (ok ? "right  " : "WRONG  ") + query));
        assertThat(verdicts).hasSize(18);
        assertThat(verdicts.entrySet().stream()
                        .filter(verdict -> verdict.getKey().startsWith("exact")))
                .allMatch(Map.Entry::getValue);
    }

    @Test
    void facetsCountAllCategoriesAlsoWithAFilter() {
        create("Schmiedehammer Nordwind", Category.TOOLS, "handleWood", "Esche");
        create("Kriegshammer Nordwind", Category.WEAPONS, "bladeLengthCm", 30);

        var all = find("Hammer", null);
        var weapons = find("Hammer", "WEAPONS");

        assertThat(all.total()).isEqualTo(2);
        assertThat(weapons.total()).isEqualTo(1);
        assertThat(weapons.items()).extracting(SearchResult.Hit::name).containsExactly("Kriegshammer Nordwind");
        assertThat(weapons.facets())
                .containsEntry(Category.TOOLS, 1L)
                .containsEntry(Category.WEAPONS, 1L)
                .isEqualTo(all.facets());
    }

    @Test
    void nothingFoundIsAnEmptyResult() {
        create("Schmiedehammer Nordwind", Category.TOOLS, "handleWood", "Esche");

        assertThat(find("Xylophon", null)).isEqualTo(new SearchResult(0, Map.of(), List.of()));
    }

    /** What people type into a search field must never reach the query language of the database. */
    @Test
    void operatorsAndQuotesAreJustText() {
        create("Hammer Nordwind", Category.TOOLS, "handleWood", "Esche");
        create("Hammer Morgenrot", Category.TOOLS, "handleWood", "Esche");
        create("Amboss Nordwind", Category.TOOLS, "handleWood", "Esche");

        assertThat(find("-Hammer", null)).isEqualTo(find("Hammer", null));
        assertThat(find("Hammer -Nordwind", null)).isEqualTo(find("Hammer Nordwind", null));
        assertThat(find("Hammer or Amboss", null).total()).isLessThan(3);

        for (var text : List.of("' or 1=1 --", "hammer & | !", "\"hammer", "(:*", "%")) {
            assertThat(find(text, null).total()).as(text).isLessThan(3);
        }
    }

    private SearchResult find(String text, String category) {
        return search.search(new SearchQuery(text, category == null ? null : Category.valueOf(category), 10));
    }

    private static List<String> ids(SearchResult result) {
        return result.items().stream().map(hit -> hit.id().toString()).toList();
    }

    private void create(String name, Category category, String attribute, Object value) {
        store.create(
                Item.create(name, null, category, Money.of("9.50", "EUR"), new Attributes(Map.of(attribute, value))),
                Instant.EPOCH);
    }

    private static Item item(JsonNode json) {
        var attributes = new HashMap<String, Object>();
        json.path("attributes")
                .properties()
                .forEach(entry -> attributes.put(
                        entry.getKey(),
                        entry.getValue().isNumber()
                                ? entry.getValue().decimalValue()
                                : entry.getValue().asString()));
        return new Item(
                new ItemId(UUID.fromString(json.path("id").asString())),
                json.path("name").asString(),
                json.path("description").asString(),
                Category.valueOf(json.path("category").asString()),
                Money.of(json.path("price").asString(), "EUR"),
                new Attributes(attributes),
                1);
    }
}
