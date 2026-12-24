package de.ibikus.appa.hephaestus.modernjava.patterns.splitter;

import java.util.List;

/** The answers in the order of the lines, and the parts nobody answered in time. */
public record OrderAnswer(String orderId, List<StockAnswer> answers, List<Integer> missing) {

    public OrderAnswer {
        answers = List.copyOf(answers);
        missing = List.copyOf(missing);
    }

    /** Silence is not a yes. */
    public boolean canBeMade() {
        return missing.isEmpty() && answers.stream().allMatch(StockAnswer::inStock);
    }
}
