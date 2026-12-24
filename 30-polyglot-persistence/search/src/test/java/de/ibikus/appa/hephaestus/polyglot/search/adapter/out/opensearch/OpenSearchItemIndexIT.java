package de.ibikus.appa.hephaestus.polyglot.search.adapter.out.opensearch;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import de.ibikus.appa.hephaestus.polyglot.search.DuelSample;
import de.ibikus.appa.hephaestus.polyglot.search.OpenSearchTestcontainers;
import de.ibikus.appa.hephaestus.polyglot.search.application.port.out.ItemIndex;
import de.ibikus.appa.hephaestus.polyglot.search.domain.IndexUnavailableException;
import de.ibikus.appa.hephaestus.polyglot.search.domain.ItemChange;
import de.ibikus.appa.hephaestus.polyglot.search.domain.ItemDocument;
import de.ibikus.appa.hephaestus.polyglot.search.domain.SearchQuery;
import de.ibikus.appa.hephaestus.polyglot.search.domain.SearchResult;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE, properties = "search.projection.enabled=false")
@Import(OpenSearchTestcontainers.class)
class OpenSearchItemIndexIT {

    private static final UUID FIRST = UUID.fromString("0198a000-0000-7000-8000-000000000001");
    private static final UUID SECOND = UUID.fromString("0198a000-0000-7000-8000-000000000002");

    @Autowired
    ItemIndex index;

    @BeforeEach
    void emptyIndex() {
        index.create("items-test");
        index.makeLive("items-test");
    }

    @Test
    void newerVersionWins() {
        apply(item(FIRST, "Hammer", 1));
        apply(item(FIRST, "Zange", 2));

        assertThat(names("Zange")).containsExactly("Zange");
        assertThat(names("Hammer")).isEmpty();
    }

    @Test
    void olderVersionIsIgnored() {
        apply(item(FIRST, "Zange", 2));
        apply(item(FIRST, "Hammer", 1), item(SECOND, "Hammer", 1));

        // the late change is skipped, the one next to it in the same batch is not
        assertThat(names("Zange")).containsExactly("Zange");
        assertThat(search("Hammer", null).items())
                .extracting(SearchResult.Hit::id)
                .containsExactly(SECOND);
    }

    @Test
    void sameEventTwiceChangesNothing() {
        apply(item(FIRST, "Hammer", 1));
        var once = index.checksum();

        apply(item(FIRST, "Hammer", 1), item(FIRST, "Hammer", 1));

        assertThat(index.checksum()).isEqualTo(once).startsWith("1:");
    }

    @Test
    void tombstoneDeletes() {
        apply(item(FIRST, "Hammer", 1), item(SECOND, "Hammer", 1));

        apply(new ItemChange.Delete(FIRST));
        apply(new ItemChange.Delete(FIRST));

        assertThat(search("Hammer", null).items())
                .extracting(SearchResult.Hit::id)
                .containsExactly(SECOND);
    }

    @Test
    void replayFromTheBeginningEndsTheSame() {
        ItemChange[] history = {
            item(FIRST, "Hammer", 1),
            item(SECOND, "Zange", 1),
            item(FIRST, "Schmiedehammer", 2),
            new ItemChange.Delete(SECOND)
        };
        apply(history);
        var before = index.checksum();

        for (var change : history) {
            apply(change);
        }

        assertThat(index.checksum()).isEqualTo(before).startsWith("1:");
    }

    @Test
    void missingIndexIsAnErrorAndIsNotCreated() {
        assertThatThrownBy(() -> index.apply("items-nobody-made", List.of(item(FIRST, "Hammer", 1))))
                .isInstanceOf(IndexUnavailableException.class);
        assertThatThrownBy(() -> index.apply("items-nobody-made", List.of(new ItemChange.Delete(FIRST))))
                .isInstanceOf(IndexUnavailableException.class);
        assertThatThrownBy(() -> index.makeLive("items-nobody-made")).isInstanceOf(IndexUnavailableException.class);
        assertThat(index.live()).contains("items-test");
    }

    @Test
    void aliasMovesToTheNewIndex() {
        apply(item(FIRST, "Hammer", 1));
        index.create("items-next");
        index.apply("items-next", List.of(item(SECOND, "Zange", 1)));
        assertThat(names("Hammer")).containsExactly("Hammer");

        index.makeLive("items-next");

        assertThat(index.live()).contains("items-next");
        assertThat(names("Hammer")).isEmpty();
        assertThat(names("Zange")).containsExactly("Zange");
    }

    /** OpenSearch shows new documents after up to a second; a new generation must not start with that gap. */
    @Test
    void newLiveIndexShowsEverythingAtOnce() {
        index.create("items-next");
        index.apply("items-next", List.of(item(FIRST, "Hammer", 1), item(SECOND, "Hammer", 1)));

        index.makeLive("items-next");

        assertThat(index.search(new SearchQuery("Hammer", null, 10)).total()).isEqualTo(2);
    }

    @Test
    void deletesTheOtherGenerationsOnly() {
        index.create("items-next");

        index.deleteAllExcept("items-test");

        assertThat(index.live()).contains("items-test");
        assertThatThrownBy(() -> index.apply("items-next", List.of(item(FIRST, "Hammer", 1))))
                .isInstanceOf(IndexUnavailableException.class);
    }

    @Test
    void findsGermanWordFormsAndUmlauts() {
        apply(item(FIRST, "Geschmiedete Schwerter", 1), item(SECOND, "Plattenrüstung für Ritter", 1));

        assertThat(names("Schwert")).containsExactly("Geschmiedete Schwerter");
        assertThat(names("plattenrüstung")).containsExactly("Plattenrüstung für Ritter");
    }

    @Test
    void facetsCountAllCategoriesAlsoWithAFilter() {
        apply(
                item(FIRST, "Hammer", 1),
                new ItemChange.Upsert(new ItemDocument(
                        SECOND, "Streitaxt mit Hammer", null, "WEAPONS", new BigDecimal("80.00"), "EUR", 1)));

        var all = search("Hammer", null);
        var weapons = search("Hammer", "WEAPONS");

        assertThat(all.total()).isEqualTo(2);
        assertThat(weapons.total()).isEqualTo(1);
        assertThat(weapons.items()).extracting(SearchResult.Hit::id).containsExactly(SECOND);
        assertThat(weapons.facets())
                .containsEntry("TOOLS", 1L)
                .containsEntry("WEAPONS", 1L)
                .isEqualTo(all.facets());
    }

    /** No winner is fixed here: the test shows what this side can do and fails only if the plain word is not found. */
    @Test
    void answersTheLabelledQueries() throws Exception {
        index.apply(
                ItemIndex.ALIAS,
                DuelSample.items().stream()
                        .<ItemChange>map(item -> new ItemChange.Upsert(new ItemDocument(
                                UUID.fromString(item.path("id").asString()),
                                item.path("name").asString(),
                                item.path("description").asString(),
                                item.path("category").asString(),
                                new BigDecimal(item.path("price").asString()),
                                "EUR",
                                1)))
                        .toList());

        var verdicts = DuelSample.judge((text, category) -> search(text, category).items().stream()
                .map(hit -> hit.id().toString())
                .toList());

        verdicts.forEach((query, ok) -> System.out.println("OpenSearch  " + (ok ? "right  " : "WRONG  ") + query));
        assertThat(verdicts).hasSize(18);
        assertThat(verdicts.entrySet().stream()
                        .filter(verdict -> verdict.getKey().startsWith("exact")))
                .allMatch(Map.Entry::getValue);
    }

    @Test
    void checksumHasTheCatalogsFormat() {
        assertThat(index.checksum()).startsWith("0:");

        apply(item(SECOND, "Zange", 1), item(FIRST, "Hammer", 3));

        assertThat(index.checksum()).isEqualTo("2:cb6fd4f04b6c");
    }

    private void apply(ItemChange... changes) {
        index.apply(ItemIndex.ALIAS, List.of(changes));
    }

    private List<String> names(String text) {
        return search(text, null).items().stream().map(SearchResult.Hit::name).toList();
    }

    /** The checksum refreshes the index: without it a search would miss the last second. */
    private SearchResult search(String text, String category) {
        index.checksum();
        return index.search(new SearchQuery(text, category, 10));
    }

    private static ItemChange item(UUID id, String name, long version) {
        return new ItemChange.Upsert(
                new ItemDocument(id, name, "Handarbeit", "TOOLS", new BigDecimal("9.50"), "EUR", version));
    }
}
