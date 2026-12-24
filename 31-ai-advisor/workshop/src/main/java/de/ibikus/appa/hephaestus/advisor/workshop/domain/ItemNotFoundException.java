package de.ibikus.appa.hephaestus.advisor.workshop.domain;

public class ItemNotFoundException extends RuntimeException {

    public ItemNotFoundException(String id) {
        super("There is no item " + id);
    }
}
