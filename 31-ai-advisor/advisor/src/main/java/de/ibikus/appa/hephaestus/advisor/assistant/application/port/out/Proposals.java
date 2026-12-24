package de.ibikus.appa.hephaestus.advisor.assistant.application.port.out;

import de.ibikus.appa.hephaestus.advisor.assistant.domain.Proposal;
import java.util.Optional;
import java.util.UUID;

public interface Proposals {

    /** Creates the proposal or writes its new state. */
    void save(Proposal proposal);

    Optional<Proposal> find(UUID id);
}
