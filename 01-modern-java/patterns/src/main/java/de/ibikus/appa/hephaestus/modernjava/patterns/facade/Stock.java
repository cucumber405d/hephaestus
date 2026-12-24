package de.ibikus.appa.hephaestus.modernjava.patterns.facade;

import java.util.HashMap;
import java.util.Map;

final class Stock {

    private final Map<String, Integer> pieces;

    Stock(Map<String, Integer> pieces) {
        this.pieces = new HashMap<>(pieces);
    }

    boolean reserve(String product) {
        if (available(product) == 0) {
            return false;
        }
        pieces.merge(product, -1, Integer::sum);
        return true;
    }

    void release(String product) {
        pieces.merge(product, 1, Integer::sum);
    }

    int available(String product) {
        return pieces.getOrDefault(product, 0);
    }
}
