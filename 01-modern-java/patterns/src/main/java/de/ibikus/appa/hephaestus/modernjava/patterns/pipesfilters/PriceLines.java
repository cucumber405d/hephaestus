package de.ibikus.appa.hephaestus.modernjava.patterns.pipesfilters;

import de.ibikus.appa.hephaestus.modernjava.java16.Money;

/** The filters for a supplier's price list, where a line is {@code material;price}. */
public final class PriceLines {

    private PriceLines() {}

    public static Filter<String, Offer> parse() {
        return (line, out) -> {
            var fields = line.split(";", 2);
            if (fields.length < 2) {
                throw new IllegalArgumentException("No price: " + line);
            }
            out.accept(new Offer(fields[0], Money.eur(fields[1])));
        };
    }

    public static Filter<Offer, Offer> notAbove(Money limit) {
        return (offer, out) -> {
            if (offer.price().amount().compareTo(limit.amount()) <= 0) {
                out.accept(offer);
            }
        };
    }

    public static Filter<Offer, String> describe() {
        return (offer, out) -> out.accept(offer.material() + " for " + offer.price());
    }
}
