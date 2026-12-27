package de.ibikus.appa.hephaestus.modernjava.patterns.halfsync;

/** One message of a furnace sensor: {@code furnace-1 820}. */
public record Reading(String furnace, int celsius) {

    static Reading parse(String text) {
        var fields = text.split(" ", 2);
        if (fields.length < 2) {
            throw new IllegalArgumentException("Not a reading: " + text);
        }
        return new Reading(fields[0], Integer.parseInt(fields[1]));
    }
}
