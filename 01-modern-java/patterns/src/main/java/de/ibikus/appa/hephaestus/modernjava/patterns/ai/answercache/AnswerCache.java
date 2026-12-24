package de.ibikus.appa.hephaestus.modernjava.patterns.ai.answercache;

import de.ibikus.appa.hephaestus.modernjava.patterns.ai.Model;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.function.Function;
import java.util.regex.MatchResult;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Semantic cache: a question that means the same as an earlier one gets the earlier answer. "Means the same" is a
 * threshold on the similarity of two vectors, and that is the risk: ANVIL-01 and ANVIL-02 are close neighbours with
 * different prices. So everything with a digit in it has to be equal, and an answer lives only as long as the knowledge
 * it was made from. Answers about one customer do not belong in here at all. One thread uses an object of this class.
 */
public final class AnswerCache {

    private record Entry(double[] vector, Set<String> numbers, String knowledge, Instant until, String answer) {}

    private static final Pattern WITH_DIGIT = Pattern.compile("[\\w-]*\\d[\\w-]*");

    private final Function<String, double[]> embedding;
    private final Model model;
    private final double threshold;
    private final Duration life;
    private final Clock clock;
    private final List<Entry> entries = new ArrayList<>();

    public AnswerCache(
            Function<String, double[]> embedding, Model model, double threshold, Duration life, Clock clock) {
        this.embedding = embedding;
        this.model = model;
        this.threshold = threshold;
        this.life = life;
        this.clock = clock;
    }

    /** @param knowledge the version of the documents the answer relies on */
    public String answer(String question, String knowledge) {
        var now = clock.instant();
        entries.removeIf(entry -> !now.isBefore(entry.until()));
        var vector = embedding.apply(question);
        var numbers = numbers(question);
        return entries.stream()
                .filter(entry -> entry.knowledge().equals(knowledge))
                .filter(entry -> entry.numbers().equals(numbers))
                .filter(entry -> similarity(entry.vector(), vector) >= threshold)
                .max(Comparator.comparingDouble(entry -> similarity(entry.vector(), vector)))
                .map(Entry::answer)
                .orElseGet(() -> {
                    var answer = model.answer(question);
                    entries.add(new Entry(vector, numbers, knowledge, now.plus(life), answer));
                    return answer;
                });
    }

    int size() {
        return entries.size();
    }

    private static Set<String> numbers(String question) {
        return WITH_DIGIT.matcher(question).results().map(MatchResult::group).collect(Collectors.toSet());
    }

    /** The cosine of the angle between two vectors: 1 for the same direction, 0 for nothing in common. */
    private static double similarity(double[] a, double[] b) {
        double product = 0;
        double squaresOfA = 0;
        double squaresOfB = 0;
        for (int i = 0; i < a.length; i++) {
            product += a[i] * b[i];
            squaresOfA += a[i] * a[i];
            squaresOfB += b[i] * b[i];
        }
        return product / Math.sqrt(squaresOfA * squaresOfB);
    }
}
