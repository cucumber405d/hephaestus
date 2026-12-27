package de.ibikus.appa.hephaestus.modernjava.patterns.blackboard;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

/** The common knowledge, one fact of each kind. The experts meet here and nowhere else. */
public final class Board {

    private final Map<Class<? extends Fact>, Fact> facts = new HashMap<>();

    public void write(Fact fact) {
        if (facts.putIfAbsent(fact.getClass(), fact) != null) {
            throw new IllegalStateException("Already on the board: " + facts.get(fact.getClass()));
        }
    }

    public <F extends Fact> Optional<F> find(Class<F> kind) {
        return Optional.ofNullable(kind.cast(facts.get(kind)));
    }

    public boolean has(Class<? extends Fact> kind) {
        return facts.containsKey(kind);
    }

    public int size() {
        return facts.size();
    }
}
