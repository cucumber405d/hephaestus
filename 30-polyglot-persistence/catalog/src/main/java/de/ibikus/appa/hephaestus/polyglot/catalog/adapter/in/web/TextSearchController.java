package de.ibikus.appa.hephaestus.polyglot.catalog.adapter.in.web;

import de.ibikus.appa.hephaestus.polyglot.catalog.application.service.TextSearchService;
import de.ibikus.appa.hephaestus.polyglot.catalog.domain.Category;
import de.ibikus.appa.hephaestus.polyglot.catalog.domain.SearchQuery;
import de.ibikus.appa.hephaestus.polyglot.catalog.domain.SearchResult;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/** The same question and the same answer as /api/search of the search service: the two sides of the duel. Only PostgreSQL answers. */
@RestController
class TextSearchController {

    private final ObjectProvider<TextSearchService> service;

    TextSearchController(ObjectProvider<TextSearchService> service) {
        this.service = service;
    }

    @GetMapping("/api/items/search")
    ResponseEntity<SearchResult> search(
            @RequestParam String q,
            @RequestParam(required = false) @Nullable Category category,
            @RequestParam(defaultValue = "20") int limit) {
        var available = service.getIfAvailable();
        if (available == null) {
            throw new ResponseStatusException(
                    HttpStatus.NOT_IMPLEMENTED, "Text search needs the catalog on PostgreSQL (CATALOG_STORE=postgres)");
        }
        var result = available.search(new SearchQuery(q, category, limit));
        return ResponseEntity.ok()
                .header(ItemsController.STORE_TIME, Long.toString(result.micros()))
                .body(result.value());
    }
}
