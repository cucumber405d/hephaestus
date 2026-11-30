package de.ibikus.appa.hephaestus.wf.ordering.application;

/** The order is not in a state that allows the request (receipt before confirmation, cancel after it). */
public class OrderStateConflict extends RuntimeException {

    public OrderStateConflict(String message) {
        super(message);
    }
}
