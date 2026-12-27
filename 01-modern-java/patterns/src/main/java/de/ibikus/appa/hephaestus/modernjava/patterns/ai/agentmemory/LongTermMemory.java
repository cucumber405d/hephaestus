package de.ibikus.appa.hephaestus.modernjava.patterns.ai.agentmemory;

import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

/**
 * What is known about each customer beyond the current conversation. One fact per topic: a newer one replaces the
 * older, otherwise the model would find both and choose. Relevance is the number of common words; a real store would
 * compare vectors, and would survive a restart.
 */
public final class LongTermMemory {

    private final Map<String, Map<String, String>> facts = new ConcurrentHashMap<>();

    public void remember(String customer, String topic, String fact) {
        facts.computeIfAbsent(customer, none -> new ConcurrentHashMap<>()).put(topic, fact);
    }

    /** The facts that have something to do with the question, the closest first. */
    public List<String> recall(String customer, String question, int limit) {
        var asked = words(question);
        return facts.getOrDefault(customer, Map.of()).entrySet().stream()
                .map(fact -> fact.getKey() + ": " + fact.getValue())
                .filter(fact -> common(asked, fact) > 0)
                .sorted(Comparator.<String>comparingLong(fact -> common(asked, fact))
                        .reversed()
                        .thenComparing(Comparator.naturalOrder()))
                .limit(limit)
                .toList();
    }

    /** The customer's right, and the reason why facts are stored by customer and not in the prompt history. */
    public void forget(String customer) {
        facts.remove(customer);
    }

    private static long common(Set<String> asked, String fact) {
        return words(fact).stream().filter(asked::contains).count();
    }

    /** Words of up to three letters are left out: "the" and "for" have something to do with everything. */
    private static Set<String> words(String text) {
        return Arrays.stream(text.toLowerCase(Locale.ROOT).split("\\W+"))
                .filter(word -> word.length() > 3)
                .collect(Collectors.toSet());
    }
}
