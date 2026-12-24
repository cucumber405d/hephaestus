package de.ibikus.appa.hephaestus.advisor.assistant.domain;

import java.util.ArrayList;
import java.util.function.BiFunction;

/**
 * Makes a prompt fit. Ollama cuts a prompt that is too long without a word, and it cuts at the beginning, where the rules
 * stand; so we cut first, and where it hurts least: the oldest messages, the summary, the weakest evidence. The rules and
 * the question always stay.
 */
public final class ContextWindow {

    /** German text has about four characters per token; three leaves room for a tokenizer that does worse. */
    private static final int CHARACTERS_PER_TOKEN = 3;

    private final int tokens;

    public ContextWindow(int tokens) {
        this.tokens = tokens;
    }

    public String fit(String rules, Evidence evidence, History history, BiFunction<Evidence, History, String> prompt) {
        while (true) {
            var text = prompt.apply(evidence, history);
            if ((rules.length() + text.length()) / CHARACTERS_PER_TOKEN <= tokens) {
                return text;
            }
            if (!history.messages().isEmpty()) {
                var messages = history.messages();
                history = new History(history.summary(), messages.subList(1, messages.size()));
            } else if (!history.summary().isEmpty()) {
                history = History.EMPTY;
            } else if (!evidence.isEmpty()) {
                evidence = withoutTheLast(evidence);
            } else {
                return text;
            }
        }
    }

    private static Evidence withoutTheLast(Evidence evidence) {
        var sections = new ArrayList<>(evidence.sections());
        var items = new ArrayList<>(evidence.items());
        if (sections.isEmpty()) {
            items.removeLast();
        } else {
            sections.removeLast();
        }
        return new Evidence(sections, items);
    }
}
