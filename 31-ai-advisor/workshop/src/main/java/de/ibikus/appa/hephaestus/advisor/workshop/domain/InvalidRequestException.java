package de.ibikus.appa.hephaestus.advisor.workshop.domain;

public class InvalidRequestException extends RuntimeException {

    public InvalidRequestException(String message) {
        super(message);
    }
}
