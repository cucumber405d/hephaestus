package de.ibikus.appa.hephaestus.modernjava.patterns.facade;

import java.util.ArrayList;
import java.util.List;

final class CourierBook {

    private final List<String> booked = new ArrayList<>();

    void book(String product, String customer) {
        booked.add(product + " -> " + customer);
    }

    List<String> booked() {
        return List.copyOf(booked);
    }
}
