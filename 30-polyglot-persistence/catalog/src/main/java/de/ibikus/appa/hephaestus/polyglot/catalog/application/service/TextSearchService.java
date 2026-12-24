package de.ibikus.appa.hephaestus.polyglot.catalog.application.service;

import de.ibikus.appa.hephaestus.polyglot.catalog.application.port.out.TextSearch;
import de.ibikus.appa.hephaestus.polyglot.catalog.domain.SearchQuery;
import de.ibikus.appa.hephaestus.polyglot.catalog.domain.SearchResult;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

/** Only with PostgreSQL. MongoDB has $text, but it finds neither typos nor halves of compounds: no match for this duel. */
@Service
@ConditionalOnProperty(name = "catalog.store", havingValue = "postgres")
public class TextSearchService {

    private final TextSearch search;

    public TextSearchService(TextSearch search) {
        this.search = search;
    }

    public Timed<SearchResult> search(SearchQuery query) {
        return Timed.of(() -> search.search(query));
    }
}
