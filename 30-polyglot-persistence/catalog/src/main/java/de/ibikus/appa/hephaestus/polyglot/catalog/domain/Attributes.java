package de.ibikus.appa.hephaestus.polyglot.catalog.domain;

import java.math.BigDecimal;
import java.util.Collections;
import java.util.Map;
import java.util.TreeMap;

/**
 * Attribute values by name: a {@link String} or a {@link BigDecimal}, sorted by name. Numbers are normalized (90.50 is
 * 90.5, 1.2E+2 is 120), so equal cards are equal whichever store they come from.
 */
public record Attributes(Map<String, Object> values) {

    public static final int MAX_INTEGER_DIGITS = 9;
    public static final int MAX_FRACTION_DIGITS = 3;

    private enum Kind {
        TEXT,
        DECIMAL,
        WHOLE
    }

    private static final Map<String, Kind> KINDS = Map.of(
            "bladeLengthCm", Kind.DECIMAL,
            "plates", Kind.WHOLE,
            "handleWood", Kind.TEXT,
            "headWeightG", Kind.WHOLE,
            "steel", Kind.TEXT,
            "weightKg", Kind.DECIMAL);

    public Attributes {
        var normalized = new TreeMap<String, Object>();
        values.forEach((name, value) -> normalized.put(name, normalize(name, value)));
        values = Collections.unmodifiableMap(normalized);
    }

    /** A copy with one attribute set. */
    public Attributes with(String name, Object value) {
        var changed = new TreeMap<>(values);
        changed.put(name, value);
        return new Attributes(changed);
    }

    /** The value as a card would hold it; an unknown attribute or a value of the wrong kind is rejected. */
    public static Object normalize(String name, Object value) {
        var kind = kind(name);
        if (kind == Kind.TEXT) {
            if (value instanceof String text) {
                return Texts.required(text, name, 100);
            }
            throw new InvalidValueException(name + " must be a text");
        }
        if (!(value instanceof Number number)) {
            throw new InvalidValueException(name + " must be a number");
        }
        var decimal = limited(name, decimal(name, number.toString()));
        if (decimal.signum() <= 0) {
            throw new InvalidValueException(name + " must be greater than 0");
        }
        if (kind == Kind.WHOLE && decimal.scale() > 0) {
            throw new InvalidValueException(name + " must be a whole number");
        }
        return decimal;
    }

    /** Reads a value written as text (a query parameter) in the kind of its attribute. */
    public static Object parse(String name, String text) {
        return kind(name) == Kind.TEXT ? normalize(name, text) : normalize(name, decimal(name, text));
    }

    /** A bound of a range: any number of a sensible size, also 0. */
    static BigDecimal bound(String name, BigDecimal value) {
        if (kind(name) == Kind.TEXT) {
            throw new InvalidValueException(name + " is a text and has no range");
        }
        return limited(name, value);
    }

    private static Kind kind(String name) {
        var kind = KINDS.get(name);
        if (kind == null) {
            throw new InvalidValueException("Unknown attribute " + name);
        }
        return kind;
    }

    private static BigDecimal decimal(String name, String text) {
        try {
            return new BigDecimal(text);
        } catch (NumberFormatException e) {
            throw new InvalidValueException(name + " must be a number");
        }
    }

    /** Checks the digits before setScale: expanding 1E+999999999 would allocate a gigabyte. */
    private static BigDecimal limited(String name, BigDecimal value) {
        var stripped = value.stripTrailingZeros();
        if (stripped.scale() > MAX_FRACTION_DIGITS
                || (long) stripped.precision() - stripped.scale() > MAX_INTEGER_DIGITS) {
            throw new InvalidValueException(name + " must have at most " + MAX_INTEGER_DIGITS + " integer and "
                    + MAX_FRACTION_DIGITS + " fraction digits");
        }
        return stripped.scale() < 0 ? stripped.setScale(0) : stripped;
    }
}
