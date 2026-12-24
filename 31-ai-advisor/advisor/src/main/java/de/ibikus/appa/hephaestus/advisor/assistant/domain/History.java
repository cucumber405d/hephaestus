package de.ibikus.appa.hephaestus.advisor.assistant.domain;

import java.util.List;

/** The conversation so far: the last messages in full, what came before them as a summary. */
public record History(String summary, List<Message> messages) {

    public enum Role {
        CUSTOMER,
        ASSISTANT
    }

    public record Message(Role role, String text) {}

    public static final History EMPTY = new History("", List.of());

    public boolean isEmpty() {
        return summary.isBlank() && messages.isEmpty();
    }
}
