package de.ibikus.appa.hephaestus.polyglot.search.adapter.in.web;

import de.ibikus.appa.hephaestus.polyglot.search.application.service.IndexGenerations;
import de.ibikus.appa.hephaestus.polyglot.search.domain.Generation;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** For operators: a real shop would not leave this open to its customers. */
@RestController
@RequestMapping("/api/search/rebuild")
class RebuildController {

    private final IndexGenerations generations;

    RebuildController(IndexGenerations generations) {
        this.generations = generations;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.ACCEPTED)
    Generation rebuild() {
        return generations.rebuild();
    }

    @GetMapping
    Generation current() {
        return generations.current();
    }
}
