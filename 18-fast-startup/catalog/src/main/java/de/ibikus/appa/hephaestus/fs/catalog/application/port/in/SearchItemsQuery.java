package de.ibikus.appa.hephaestus.fs.catalog.application.port.in;

import de.ibikus.appa.hephaestus.fs.catalog.domain.Item;
import de.ibikus.appa.hephaestus.fs.catalog.domain.ItemSearchCriteria;
import de.ibikus.appa.hephaestus.fs.catalog.domain.Page;
import de.ibikus.appa.hephaestus.fs.catalog.domain.PageRequest;

/** Driving port: item search with filters, sorting and offset pagination. */
public interface SearchItemsQuery {

    Page<Item> search(ItemSearchCriteria criteria, PageRequest pageRequest);
}
