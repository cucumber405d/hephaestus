package de.ibikus.appa.hephaestus.modernjava.patterns.prototype;

import java.util.List;
import java.util.stream.Stream;

/**
 * A finished blade specification serves as the sample for the next one. The classic prototype is a mutable object
 * with {@code clone()} or {@code copy()}, and the difficult question is how deep to copy. A record has no such
 * question: nothing can change, so a copy shares every part that stays the same.
 */
public record BladeSpec(String steel, int lengthCm, String handle, List<String> engravings) {

    public BladeSpec {
        engravings = List.copyOf(engravings);
    }

    // tag::with[]
    public BladeSpec withLengthCm(int newLengthCm) {
        return new BladeSpec(steel, newLengthCm, handle, engravings);
    }

    public BladeSpec withEngraving(String text) {
        return new BladeSpec(
                steel,
                lengthCm,
                handle,
                Stream.concat(engravings.stream(), Stream.of(text)).toList());
    }
    // end::with[]
}
