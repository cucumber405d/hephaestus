package de.ibikus.appa.hephaestus.advisor.assistant.domain;

import java.util.UUID;

/** The customer has thought about it for too long; price and stock may be others by now. */
public class ProposalExpiredException extends RuntimeException {

    public ProposalExpiredException(UUID id) {
        super("The proposal " + id + " has expired");
    }
}
