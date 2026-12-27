package de.ibikus.appa.hephaestus.modernjava.patterns.ai;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

/** A model that says what the test has written down, in that order, and remembers what it was asked. */
public final class ScriptedModel implements Model {

    private final Deque<String> answers;
    private final List<String> prompts = new ArrayList<>();

    private ScriptedModel(List<String> answers) {
        this.answers = new ArrayDeque<>(answers);
    }

    public static ScriptedModel saying(String... answers) {
        return new ScriptedModel(List.of(answers));
    }

    @Override
    public synchronized String answer(String prompt) {
        prompts.add(prompt);
        if (answers.isEmpty()) {
            throw new AssertionError("The script has no answer to: " + prompt);
        }
        return answers.poll();
    }

    public synchronized List<String> prompts() {
        return List.copyOf(prompts);
    }
}
