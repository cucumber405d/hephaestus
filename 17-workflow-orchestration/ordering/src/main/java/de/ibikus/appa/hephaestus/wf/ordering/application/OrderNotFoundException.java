package de.ibikus.appa.hephaestus.wf.ordering.application;

import java.util.UUID;

/** No order with this id. */
public class OrderNotFoundException extends RuntimeException {

    public OrderNotFoundException(UUID id) {
        super("order " + id + " not found");
    }
}
