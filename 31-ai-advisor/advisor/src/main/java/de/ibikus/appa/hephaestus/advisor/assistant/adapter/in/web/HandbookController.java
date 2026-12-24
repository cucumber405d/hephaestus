package de.ibikus.appa.hephaestus.advisor.assistant.adapter.in.web;

import de.ibikus.appa.hephaestus.advisor.assistant.application.service.HandbookService;
import de.ibikus.appa.hephaestus.advisor.assistant.domain.InvalidRequestException;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** The search on its own: the evaluation measures it before any model has written a word. */
@RestController
class HandbookController {

    record Hit(String id, String title, double score) {}

    private final HandbookService handbook;

    HandbookController(HandbookService handbook) {
        this.handbook = handbook;
    }

    @GetMapping("/api/handbook/search")
    List<Hit> search(@RequestParam String q, @RequestParam(defaultValue = "5") int limit) {
        if (q.isBlank() || limit < 1 || limit > 20) {
            throw new InvalidRequestException("q must not be empty, limit is 1 to 20");
        }
        return handbook.search(q, limit).stream()
                .map(found -> new Hit(found.section().id(), found.section().title(), found.score()))
                .toList();
    }
}
