package de.ibikus.appa.hephaestus.polyglot.search.adapter.in.web;

import de.ibikus.appa.hephaestus.polyglot.search.application.service.SearchService;
import de.ibikus.appa.hephaestus.polyglot.search.application.service.Timed;
import de.ibikus.appa.hephaestus.polyglot.search.domain.SearchQuery;
import de.ibikus.appa.hephaestus.polyglot.search.domain.SearchResult;
import org.jspecify.annotations.Nullable;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Search over REST; the header tells the time of the store alone, as in the catalog. */
@RestController
@RequestMapping("/api/search")
class SearchController {

    record Checksum(String checksum) {}

    private final SearchService service;

    SearchController(SearchService service) {
        this.service = service;
    }

    @GetMapping
    ResponseEntity<SearchResult> search(
            @RequestParam String q,
            @RequestParam(required = false) @Nullable String category,
            @RequestParam(defaultValue = "20") int limit) {
        return answer(service.search(new SearchQuery(q, category, limit)));
    }

    @GetMapping("/checksum")
    ResponseEntity<Checksum> checksum() {
        var checksum = service.checksum();
        return answer(new Timed<>(new Checksum(checksum.value()), checksum.micros()));
    }

    private static <T> ResponseEntity<T> answer(Timed<T> result) {
        return ResponseEntity.ok()
                .header("X-Store-Time-Us", Long.toString(result.micros()))
                .body(result.value());
    }
}
