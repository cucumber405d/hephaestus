package de.ibikus.appa.hephaestus.polyglot.catalog.adapter.in.web;

import static org.assertj.core.api.Assertions.assertThat;

import de.ibikus.appa.hephaestus.polyglot.catalog.application.service.CardService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.assertj.MockMvcTester;

/** The catalog on MongoDB: the search says that there is none, "search" is not taken for a broken item id. */
@WebMvcTest(
        controllers = {TextSearchController.class, ItemsController.class},
        properties = "catalog.store=mongo")
class NoTextSearchTest {

    @Autowired
    MockMvcTester mvc;

    @MockitoBean
    CardService cards;

    @Test
    void saysThatThisStoreHasNoTextSearch() {
        var result = mvc.get().uri("/api/items/search?q=Hammer").exchange();

        assertThat(result).hasStatus(501);
        assertThat(result).bodyJson().extractingPath("$.detail").asString().contains("PostgreSQL");
    }
}
