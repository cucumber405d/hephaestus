package de.ibikus.appa.hephaestus.polyglot.search.domain;

import java.util.Map;

/**
 * How far a reader is, by partition.
 *
 * @param positions the next offset to read; everything before it is in the index
 * @param ends the offset the next change will get
 */
public record FeedProgress(Map<Integer, Long> positions, Map<Integer, Long> ends) {

    public FeedProgress {
        positions = Map.copyOf(positions);
        ends = Map.copyOf(ends);
    }

    /** Changes still to read. */
    public long lag() {
        return ends.entrySet().stream()
                .mapToLong(end -> Math.max(0, end.getValue() - position(end.getKey())))
                .sum();
    }

    public boolean reached(Map<Integer, Long> earlierEnds) {
        return earlierEnds.entrySet().stream().allMatch(end -> position(end.getKey()) >= end.getValue());
    }

    private long position(int partition) {
        return positions.getOrDefault(partition, 0L);
    }
}
