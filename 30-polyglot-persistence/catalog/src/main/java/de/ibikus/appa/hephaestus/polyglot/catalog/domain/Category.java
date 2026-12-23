package de.ibikus.appa.hephaestus.polyglot.catalog.domain;

import java.util.Set;

/** The kind of an item; it decides which attributes the item may have and which one it must have. */
public enum Category {
    WEAPONS("bladeLengthCm", Set.of()),
    ARMOR("plates", Set.of()),
    TOOLS("handleWood", Set.of("headWeightG"));

    private static final Set<String> COMMON = Set.of("steel", "weightKg");

    private final String required;
    private final Set<String> optional;

    Category(String required, Set<String> optional) {
        this.required = required;
        this.optional = optional;
    }

    void check(Attributes attributes) {
        var names = attributes.values().keySet();
        for (var name : names) {
            if (!name.equals(required) && !optional.contains(name) && !COMMON.contains(name)) {
                throw new InvalidValueException("Category " + this + " has no attribute " + name);
            }
        }
        if (!names.contains(required)) {
            throw new InvalidValueException("Category " + this + " requires attribute " + required);
        }
    }
}
