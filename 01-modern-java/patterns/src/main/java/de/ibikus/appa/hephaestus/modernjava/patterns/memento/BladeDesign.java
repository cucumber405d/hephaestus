package de.ibikus.appa.hephaestus.modernjava.patterns.memento;

import java.util.ArrayList;
import java.util.List;

/**
 * A design in progress that can go back to a saved state. A public record would be a poor snapshot: its accessors and
 * its {@code toString} show every component. So the record is private, and the outside holds it as a
 * {@link Snapshot}, which has no methods at all.
 */
public final class BladeDesign {

    private int lengthCm;
    private final List<String> engravings = new ArrayList<>();

    public BladeDesign(int lengthCm) {
        this.lengthCm = lengthCm;
    }

    public void resize(int newLengthCm) {
        lengthCm = newLengthCm;
    }

    public void engrave(String text) {
        engravings.add(text);
    }

    // tag::snapshot[]
    public sealed interface Snapshot {}

    private record State(int lengthCm, List<String> engravings) implements Snapshot {

        @Override
        public String toString() {
            return "Snapshot";
        }
    }

    public Snapshot save() {
        return new State(lengthCm, List.copyOf(engravings));
    }

    public void restore(Snapshot snapshot) {
        switch (snapshot) {
            case State(var savedLengthCm, var savedEngravings) -> {
                lengthCm = savedLengthCm;
                engravings.clear();
                engravings.addAll(savedEngravings);
            }
        }
    }
    // end::snapshot[]

    @Override
    public String toString() {
        return lengthCm + " cm " + engravings;
    }
}
