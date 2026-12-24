package de.ibikus.appa.hephaestus.advisor.assistant.domain;

public class InvalidRequestException extends RuntimeException {

    public InvalidRequestException(String message) {
        super(message);
    }
}
