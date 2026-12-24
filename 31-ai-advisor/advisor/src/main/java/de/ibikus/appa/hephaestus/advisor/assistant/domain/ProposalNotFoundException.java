package de.ibikus.appa.hephaestus.advisor.assistant.domain;

import java.util.UUID;

/** There is no proposal with this id. */
public class ProposalNotFoundException extends RuntimeException {

    public ProposalNotFoundException(UUID id) {
        super("There is no proposal " + id);
    }
}
