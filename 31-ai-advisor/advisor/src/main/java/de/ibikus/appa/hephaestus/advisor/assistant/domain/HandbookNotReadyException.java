package de.ibikus.appa.hephaestus.advisor.assistant.domain;

/** The handbook has not been read yet, because the model that turns it into vectors was not there. */
public class HandbookNotReadyException extends RuntimeException {

    public HandbookNotReadyException() {
        super("The handbook is not loaded yet");
    }
}
