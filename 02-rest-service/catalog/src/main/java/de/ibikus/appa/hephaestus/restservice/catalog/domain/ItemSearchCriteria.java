package de.ibikus.appa.hephaestus.restservice.catalog.domain;

import java.math.BigDecimal;
import java.util.List;
import org.jspecify.annotations.Nullable;

/** Filters and sort order of an item search; all filters are optional (null). Sorted by name when no order is given. */
public record ItemSearchCriteria(
        @Nullable CategoryId category,
        @Nullable BigDecimal minPrice,
        @Nullable BigDecimal maxPrice,
        @Nullable String nameContains,
        List<SortOrder> sort) {

    public ItemSearchCriteria {
        if (minPrice != null && maxPrice != null && minPrice.compareTo(maxPrice) > 0) {
            throw new InvalidValueException("minPrice must not be greater than maxPrice");
        }
        sort = sort == null || sort.isEmpty() ? List.of(new SortOrder(SortField.NAME, false)) : List.copyOf(sort);
    }
}
