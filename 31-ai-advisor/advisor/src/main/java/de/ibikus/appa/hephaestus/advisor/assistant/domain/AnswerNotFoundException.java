package de.ibikus.appa.hephaestus.advisor.assistant.domain;

import java.util.UUID;

public class AnswerNotFoundException extends RuntimeException {

    public AnswerNotFoundException(UUID id) {
        super("There is no answer " + id);
    }
}
