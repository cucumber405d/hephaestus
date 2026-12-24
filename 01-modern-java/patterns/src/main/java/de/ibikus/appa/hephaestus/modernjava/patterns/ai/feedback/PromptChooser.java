package de.ibikus.appa.hephaestus.modernjava.patterns.ai.feedback;

import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Chooses among variants of a prompt by what customers thought of the answers (the UCB1 rule for bandits). The better
 * one is used more and more; the others are tried again from time to time, because a few bad ratings may be bad luck.
 * Only the choice adapts, the variants are written by people. One thread uses an object of this class.
 */
public final class PromptChooser {

    private static final class Score {
        private int rated;
        private int helpful;
    }

    private final Map<String, Score> scores = new LinkedHashMap<>();
    private int ratings;

    public PromptChooser(List<String> variants) {
        if (variants.isEmpty()) {
            throw new IllegalArgumentException("Nothing to choose from");
        }
        variants.forEach(variant -> scores.put(variant, new Score()));
    }

    // tag::next[]
    public String next() {
        return scores.entrySet().stream()
                .max(Comparator.comparingDouble(entry -> promise(entry.getValue())))
                .orElseThrow()
                .getKey();
    }

    /** The share of helpful answers plus a bonus for what has been tried little. */
    private double promise(Score score) {
        return score.rated == 0
                ? Double.POSITIVE_INFINITY
                : (double) score.helpful / score.rated + Math.sqrt(2 * Math.log(ratings) / score.rated);
    }
    // end::next[]

    public void rate(String variant, boolean helpful) {
        var score = scores.get(variant);
        if (score == null) {
            throw new IllegalArgumentException("Unknown variant: " + variant);
        }
        ratings++;
        score.rated++;
        if (helpful) {
            score.helpful++;
        }
    }
}
