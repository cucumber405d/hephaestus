package de.ibikus.appa.hephaestus.polyglot.search.application.port.out;

import de.ibikus.appa.hephaestus.polyglot.search.domain.ItemChange;
import de.ibikus.appa.hephaestus.polyglot.search.domain.SearchQuery;
import de.ibikus.appa.hephaestus.polyglot.search.domain.SearchResult;
import java.util.List;
import java.util.Optional;

/**
 * The search index. Readers use the alias {@link #ALIAS}; which index is behind it may change at any moment. Every
 * method throws {@link de.ibikus.appa.hephaestus.polyglot.search.domain.IndexUnavailableException} when the index does
 * not answer or does not exist.
 */
public interface ItemIndex {

    String ALIAS = "items";

    /** Creates an empty index with our mapping; what is left of an earlier one with this name is deleted. */
    void create(String index);

    /** The index behind the alias. */
    Optional<String> live();

    /** Points the alias to this index, away from the old one, in one step. */
    void makeLive(String index);

    /**
     * Writes the changes. A change that is not newer than the document is skipped, so repeated and late events do no
     * harm. The index has to exist: a missing one is an error, not a reason to create it with a guessed mapping.
     */
    void apply(String index, List<ItemChange> changes);

    /** Deletes the indexes of all other generations. */
    void deleteAllExcept(String index);

    SearchResult search(SearchQuery query);

    /** Of the live index, in the catalog's format. */
    String checksum();
}
