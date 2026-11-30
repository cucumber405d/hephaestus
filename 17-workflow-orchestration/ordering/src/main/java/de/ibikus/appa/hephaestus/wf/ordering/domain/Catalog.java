package de.ibikus.appa.hephaestus.wf.ordering.domain;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

/** The fixed price list of the workshop (as in 10), in EUR. */
public final class Catalog {

    private static final Map<String, BigDecimal> PRICES = Map.of(
            "ANVIL-01", new BigDecimal("120.00"),
            "HAMMER-01", new BigDecimal("35.00"),
            "TONGS-01", new BigDecimal("18.50"));

    private Catalog() {}

    /** Sum of the lines; throws {@link UnknownSkuException} for an article not in the list. */
    public static BigDecimal total(List<OrderLine> lines) {
        return lines.stream()
                .map(line -> price(line.sku()).multiply(BigDecimal.valueOf(line.quantity())))
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private static BigDecimal price(String sku) {
        var price = PRICES.get(sku);
        if (price == null) {
            throw new UnknownSkuException(sku);
        }
        return price;
    }
}
