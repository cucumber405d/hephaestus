package de.ibikus.appa.hephaestus.advisor.assistant.domain;

import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;

/**
 * Reciprocal rank fusion: two searches whose scores cannot be compared are merged by the places they give. A value gets
 * {@code 1 / (60 + place)} from each list, so being named by both counts more than being first in one.
 */
public final class RankFusion {

    private static final int DAMPING = 60;

    public record Ranked<T>(T value, double score) {}

    private RankFusion() {}

    // tag::merge[]
    public static <T> List<Ranked<T>> merge(List<List<T>> lists, int limit) {
        var scores = new LinkedHashMap<T, Double>();
        int longest = lists.stream().mapToInt(List::size).max().orElse(0);
        for (int place = 0; place < longest; place++) {
            for (var list : lists) {
                if (place < list.size()) {
                    scores.merge(list.get(place), 1.0 / (DAMPING + place + 1), Double::sum);
                }
            }
        }
        // the sort is stable: at equal scores the order of first appearance stays
        return scores.entrySet().stream()
                .map(entry -> new Ranked<>(entry.getKey(), entry.getValue()))
                .sorted(Comparator.comparingDouble((Ranked<T> ranked) -> ranked.score())
                        .reversed())
                .limit(limit)
                .toList();
    }
    // end::merge[]
}
