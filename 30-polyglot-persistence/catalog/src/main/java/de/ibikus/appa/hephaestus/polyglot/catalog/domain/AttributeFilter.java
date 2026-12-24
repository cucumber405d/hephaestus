package de.ibikus.appa.hephaestus.polyglot.catalog.domain;

import java.math.BigDecimal;
import org.jspecify.annotations.Nullable;

/** A condition on one attribute. Only known attributes get this far, so a store may put the name into its query. */
public sealed interface AttributeFilter {

    String name();

    /** The attribute has exactly this value. */
    record Equal(String name, Object value) implements AttributeFilter {

        public Equal {
            value = Attributes.normalize(name, value);
        }
    }

    /** The numeric attribute lies between the bounds, both inclusive; a missing bound is open. */
    record Range(
            String name,
            @Nullable BigDecimal from,
            @Nullable BigDecimal to) implements AttributeFilter {

        public Range {
            if (from == null && to == null) {
                throw new InvalidValueException("A range needs at least one bound");
            }
            from = from == null ? null : Attributes.bound(name, from);
            to = to == null ? null : Attributes.bound(name, to);
            if (from != null && to != null && from.compareTo(to) > 0) {
                throw new InvalidValueException("The range of " + name + " is empty");
            }
        }
    }
}
