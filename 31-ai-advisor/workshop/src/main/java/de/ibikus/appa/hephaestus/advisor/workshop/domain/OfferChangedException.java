package de.ibikus.appa.hephaestus.advisor.workshop.domain;

/** The price is not the one the customer agreed to, or there are not enough pieces; carries the offer as it is now. */
public class OfferChangedException extends RuntimeException {

    private final transient Item item;

    public OfferChangedException(Item item, String reason) {
        super(reason);
        this.item = item;
    }

    public Item item() {
        return item;
    }
}
