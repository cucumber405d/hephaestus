package de.ibikus.appa.hephaestus.modernjava.patterns.ai.crew;

import de.ibikus.appa.hephaestus.modernjava.patterns.ai.Model;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;

/**
 * Several agents work on one question: the foreman divides it, each specialist answers a part at the same time as the
 * others and sees nothing else, the foreman puts the parts together. A specialist who fails costs a part, not the
 * answer. The agents live in one process here; as services of their own they would need a protocol, timeouts and an
 * identity each.
 */
public final class Crew {

    /** @param missing the roles that have not delivered; the reader has to know that the answer is incomplete */
    public record Answer(String text, List<String> missing) {}

    private record Part(String role, String question) {}

    private final Model foreman;
    private final Map<String, Model> specialists;

    public Crew(Model foreman, Map<String, Model> specialists) {
        this.foreman = foreman;
        this.specialists = Map.copyOf(specialists);
    }

    // tag::answer[]
    public Answer answer(String question) throws InterruptedException {
        var parts = read(foreman.answer("Divide among %s, one 'role: question' a line: %s"
                .formatted(specialists.keySet().stream().sorted().toList(), question)));
        var found = new ArrayList<String>();
        var missing = new ArrayList<String>();
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            var answers = executor.invokeAll(parts.stream().map(this::work).toList());
            for (int i = 0; i < parts.size(); i++) {
                var role = parts.get(i).role();
                try {
                    found.add(role + ": " + answers.get(i).get());
                } catch (ExecutionException e) {
                    missing.add(role);
                }
            }
        }
        var text = foreman.answer(
                "Question: %s\nFound: %s\nMissing: %s\nPut it together:".formatted(question, found, missing));
        return new Answer(text, List.copyOf(missing));
    }
    // end::answer[]

    private Callable<String> work(Part part) {
        return () -> {
            var specialist = specialists.get(part.role());
            if (specialist == null) {
                throw new IllegalArgumentException("The foreman has invented a colleague: " + part.role());
            }
            return specialist.answer(part.question());
        };
    }

    private static List<Part> read(String division) {
        return division.lines()
                .filter(line -> line.contains(":"))
                .map(line -> line.split(":", 2))
                .map(sides -> new Part(sides[0].strip(), sides[1].strip()))
                .toList();
    }
}
