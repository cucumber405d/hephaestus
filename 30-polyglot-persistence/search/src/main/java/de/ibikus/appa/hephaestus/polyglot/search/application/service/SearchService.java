package de.ibikus.appa.hephaestus.polyglot.search.application.service;

import de.ibikus.appa.hephaestus.polyglot.search.application.port.out.ItemIndex;
import de.ibikus.appa.hephaestus.polyglot.search.domain.SearchQuery;
import de.ibikus.appa.hephaestus.polyglot.search.domain.SearchResult;
import org.springframework.stereotype.Service;

/** The use cases of the search. */
@Service
public class SearchService {

    private final ItemIndex index;

    public SearchService(ItemIndex index) {
        this.index = index;
    }

    public Timed<SearchResult> search(SearchQuery query) {
        return Timed.of(() -> index.search(query));
    }

    public Timed<String> checksum() {
        return Timed.of(index::checksum);
    }
}
