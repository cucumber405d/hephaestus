package de.ibikus.appa.hephaestus.polyglot.search.adapter.in.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import de.ibikus.appa.hephaestus.polyglot.search.application.port.out.ItemIndex;
import de.ibikus.appa.hephaestus.polyglot.search.application.service.SearchService;
import de.ibikus.appa.hephaestus.polyglot.search.domain.IndexUnavailableException;
import de.ibikus.appa.hephaestus.polyglot.search.domain.SearchQuery;
import de.ibikus.appa.hephaestus.polyglot.search.domain.SearchResult;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

@WebMvcTest(SearchController.class)
@Import(SearchService.class)
class SearchControllerTest {

    @Autowired
    MockMvcTester mvc;

    @MockitoBean
    ItemIndex index;

    @Test
    void findsItemsWithFacets() {
        var id = UUID.randomUUID();
        when(index.search(new SearchQuery("Hammer", "TOOLS", 5)))
                .thenReturn(new SearchResult(
                        7,
                        Map.of("TOOLS", 7L, "WEAPONS", 2L),
                        List.of(new SearchResult.Hit(id, "Schmiedehammer", "TOOLS", 1.5))));

        var result = get("/api/search?q=Hammer&category=TOOLS&limit=5");

        assertThat(result).hasStatusOk().containsHeader("X-Store-Time-Us");
        assertThat(result).bodyJson().extractingPath("$.total").isEqualTo(7);
        assertThat(result).bodyJson().extractingPath("$.facets.WEAPONS").isEqualTo(2);
        assertThat(result).bodyJson().extractingPath("$.items[0].id").isEqualTo(id.toString());
        assertThat(result).bodyJson().extractingPath("$.items[0].name").isEqualTo("Schmiedehammer");
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "?q=", "?q=Hammer&limit=0", "?q=Hammer&limit=many"})
    void rejectsAWrongQuery(String query) {
        assertProblem(get("/api/search" + query), 400, "invalid-request");
    }

    @Test
    void missingIndexIs503AndNotAnEmptyResult() {
        when(index.search(any())).thenThrow(new IndexUnavailableException("opensearch:9200 has no index"));

        var result = get("/api/search?q=Hammer");

        assertProblem(result, 503, "store-unavailable");
        assertThat(result).bodyText().doesNotContain("9200");
    }

    @Test
    void tellsTheChecksum() {
        when(index.checksum()).thenReturn("2:cb6fd4f04b6c");

        assertThat(get("/api/search/checksum"))
                .hasStatusOk()
                .bodyJson()
                .extractingPath("$.checksum")
                .isEqualTo("2:cb6fd4f04b6c");
    }

    private MvcTestResult get(String uri) {
        return mvc.get().uri(uri).exchange();
    }

    private static void assertProblem(MvcTestResult result, int status, String type) {
        assertThat(result).hasStatus(status);
        assertThat(result)
                .bodyJson()
                .extractingPath("$.type")
                .isEqualTo("https://hephaestus.ibikus.de/problems/" + type);
    }
}
