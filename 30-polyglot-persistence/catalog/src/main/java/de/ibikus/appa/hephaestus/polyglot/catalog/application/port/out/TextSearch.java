package de.ibikus.appa.hephaestus.polyglot.catalog.application.port.out;

import de.ibikus.appa.hephaestus.polyglot.catalog.domain.SearchQuery;
import de.ibikus.appa.hephaestus.polyglot.catalog.domain.SearchResult;

/** Search with the means of the card store itself: the other side of the duel with the search service. */
public interface TextSearch {

    SearchResult search(SearchQuery query);
}
