package de.ibikus.appa.hephaestus.polyglot.catalog.adapter.in.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import de.ibikus.appa.hephaestus.polyglot.catalog.application.port.out.TextSearch;
import de.ibikus.appa.hephaestus.polyglot.catalog.application.service.TextSearchService;
import de.ibikus.appa.hephaestus.polyglot.catalog.domain.Category;
import de.ibikus.appa.hephaestus.polyglot.catalog.domain.SearchQuery;
import de.ibikus.appa.hephaestus.polyglot.catalog.domain.SearchResult;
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

@WebMvcTest(TextSearchController.class)
@Import(TextSearchService.class)
class TextSearchControllerTest {

    @Autowired
    MockMvcTester mvc;

    @MockitoBean
    TextSearch search;

    @Test
    void answersLikeTheSearchService() {
        var id = UUID.randomUUID();
        when(search.search(new SearchQuery("Hammer", Category.TOOLS, 5)))
                .thenReturn(new SearchResult(
                        7,
                        Map.of(Category.TOOLS, 7L),
                        List.of(new SearchResult.Hit(id, "Schmiedehammer", Category.TOOLS, 1.5))));

        var result = mvc.get()
                .uri("/api/items/search?q=Hammer&category=TOOLS&limit=5")
                .exchange();

        assertThat(result).hasStatusOk().containsHeader("X-Store-Time-Us");
        assertThat(result).bodyJson().extractingPath("$.total").isEqualTo(7);
        assertThat(result).bodyJson().extractingPath("$.facets.TOOLS").isEqualTo(7);
        assertThat(result).bodyJson().extractingPath("$.items[0].id").isEqualTo(id.toString());
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "?q=", "?q=Hammer&limit=0", "?q=Hammer&category=BOATS"})
    void rejectsAWrongQuery(String query) {
        assertThat(mvc.get().uri("/api/items/search" + query).exchange()).hasStatus(400);
    }
}
